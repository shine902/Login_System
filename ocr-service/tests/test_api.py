"""FastAPI Sidecar 接口测试。"""

import io

from fastapi.testclient import TestClient
from PIL import Image

from app.config import Settings
from app.engine import InvalidImageError
from app.extractor import ExtractedIdCard
from app.main import create_app


class _FakeEngine:
    def __init__(self, result=None, error=None):
        self._result = result
        self._error = error

    def recognize_bytes(self, image_bytes: bytes) -> ExtractedIdCard:
        if self._error is not None:
            raise self._error
        return self._result


def _tiny_png() -> bytes:
    buf = io.BytesIO()
    Image.new("RGB", (32, 32), color=(255, 255, 255)).save(buf, format="PNG")
    return buf.getvalue()


def _test_settings(max_bytes: int = 1024 * 1024) -> Settings:
    return Settings(
        host="127.0.0.1",
        port=8090,
        max_side=1280,
        max_bytes=max_bytes,
        log_level="WARNING",
        det_model_path="",
        cls_model_path="",
        rec_model_path="",
    )


def test_health_returns_up():
    app = create_app(_test_settings(), engine=_FakeEngine(ExtractedIdCard("张三", "11010519491231002X")))
    with TestClient(app) as client:
        resp = client.get("/health")
        assert resp.status_code == 200
        assert resp.json()["status"] == "UP"


def test_recognize_returns_extracted_fields():
    app = create_app(_test_settings(), engine=_FakeEngine(ExtractedIdCard("张三", "11010519491231002X")))
    with TestClient(app) as client:
        resp = client.post(
            "/ocr/id-card",
            files={"file": ("id.png", _tiny_png(), "image/png")},
        )
        assert resp.status_code == 200
        assert resp.json() == {
            "name": "张三",
            "idCardNo": "11010519491231002X",
            "partial": False,
        }


def test_recognize_rejects_empty_and_oversized_and_invalid_image():
    app = create_app(_test_settings(max_bytes=128), engine=_FakeEngine(error=InvalidImageError("无效图片")))
    with TestClient(app) as client:
        assert client.post("/ocr/id-card", files={"file": ("empty.png", b"", "image/png")}).status_code == 400
        assert client.post("/ocr/id-card", files={"file": ("big.png", b"x" * 200, "image/png")}).status_code == 400
        assert client.post("/ocr/id-card", files={"file": ("bad.png", b"not-a-png", "image/png")}).status_code == 400
