"""FastAPI 入口：提供内部 /health 与 /ocr/id-card 接口，严禁落盘和打印敏感明文。"""

from __future__ import annotations

import logging
import time
from contextlib import asynccontextmanager
from typing import Optional, Protocol

from fastapi import FastAPI, File, HTTPException, UploadFile
from fastapi.concurrency import run_in_threadpool
from fastapi.responses import JSONResponse

from app.config import Settings, load_settings
from app.engine import InvalidImageError, create_engine
from app.extractor import ExtractedIdCard


class OcrEngineProtocol(Protocol):
    def recognize_bytes(self, image_bytes: bytes) -> ExtractedIdCard: ...


def create_app(
    settings: Optional[Settings] = None,
    engine: Optional[OcrEngineProtocol] = None,
) -> FastAPI:
    cfg = settings or load_settings()
    logging.basicConfig(
        level=getattr(logging, cfg.log_level, logging.INFO),
        format="%(asctime)s %(levelname)s [%(name)s] %(message)s",
    )
    logger = logging.getLogger("ocr-service")

    state: dict[str, Optional[OcrEngineProtocol]] = {"engine": engine}

    @asynccontextmanager
    async def lifespan(_app: FastAPI):
        if state["engine"] is None:
            state["engine"] = create_engine(cfg)
        yield

    app = FastAPI(
        title="Entry System OCR Sidecar",
        version="1.0.0",
        docs_url=None,
        redoc_url=None,
        openapi_url=None,
        lifespan=lifespan,
    )

    @app.get("/health")
    def health():
        ready = state["engine"] is not None
        status_code = 200 if ready else 503
        return JSONResponse(
            status_code=status_code,
            content={
                "status": "UP" if ready else "STARTING",
                "engine": "rapidocr-onnxruntime",
            },
        )

    @app.post("/ocr/id-card")
    async def recognize_id_card(file: UploadFile = File(...)):
        active_engine = state["engine"]
        if active_engine is None:
            raise HTTPException(status_code=503, detail="OCR 引擎尚未就绪")

        # 仅在内存中读取图片字节流，绝不写磁盘
        data = await file.read(cfg.max_bytes + 1)
        await file.close()
        if not data:
            raise HTTPException(status_code=400, detail="请上传身份证照片")
        if len(data) > cfg.max_bytes:
            raise HTTPException(status_code=400, detail="图片大小超过限制")

        started = time.perf_counter()
        try:
            result = await run_in_threadpool(active_engine.recognize_bytes, data)
        except InvalidImageError as exc:
            raise HTTPException(status_code=400, detail=str(exc)) from exc
        except Exception as exc:
            logger.exception("身份证 OCR 推理失败")
            raise HTTPException(status_code=500, detail="身份证识别内部错误") from exc

        elapsed_ms = int((time.perf_counter() - started) * 1000)
        # 日志仅记录耗时与字段命中状态，严禁输出姓名与身份证号明文
        logger.info(
            "ocr_id_card completed elapsedMs=%d hasName=%s hasIdCard=%s bytes=%d",
            elapsed_ms,
            bool(result.name),
            bool(result.id_card_no),
            len(data),
        )

        return {
            "name": result.name,
            "idCardNo": result.id_card_no,
            "partial": not result.complete,
        }

    return app


app = create_app()

if __name__ == "__main__":
    import uvicorn

    cfg = load_settings()
    uvicorn.run(
        "app.main:app",
        host=cfg.host,
        port=cfg.port,
        log_level=cfg.log_level.lower(),
    )
