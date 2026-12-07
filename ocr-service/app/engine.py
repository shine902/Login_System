"""基于 RapidOCR (ONNX Runtime / PP-OCRv4) 的纯内存身份证识别引擎。"""

from __future__ import annotations

import io
import logging
from typing import Optional

import numpy as np
from PIL import Image, ImageOps, UnidentifiedImageError

from app.config import Settings
from app.extractor import ExtractedIdCard, OcrLine, extract_id_card_fields, looks_like_back_side

logger = logging.getLogger(__name__)


class InvalidImageError(ValueError):
    """上传内容不是有效图片或无法解码。"""


class IdCardOcrEngine:
    """封装 RapidOCR 推理，纯内存处理图片字节流，绝不写磁盘。"""

    def __init__(self, settings: Settings) -> None:
        self._settings = settings
        self._ocr = self._build_ocr(settings)

    @staticmethod
    def _build_ocr(settings: Settings):
        from rapidocr_onnxruntime import RapidOCR

        kwargs = {}
        if settings.det_model_path:
            kwargs["det_model_path"] = settings.det_model_path
        if settings.cls_model_path:
            kwargs["cls_model_path"] = settings.cls_model_path
        if settings.rec_model_path:
            kwargs["rec_model_path"] = settings.rec_model_path
        return RapidOCR(**kwargs)

    def recognize_bytes(self, image_bytes: bytes) -> ExtractedIdCard:
        image = self._decode_and_resize(image_bytes)
        try:
            best = ExtractedIdCard(name="", id_card_no="")
            # 优先识别原方向；若未拿到完整姓名+身份证号，自动尝试 90°/180°/270° 旋转兜底
            for angle in (0, 90, 270, 180):
                candidate_img = image if angle == 0 else image.rotate(-angle, expand=True)
                lines = self._run_ocr(candidate_img)
                if looks_like_back_side(lines):
                    return ExtractedIdCard(name="", id_card_no="")
                result = extract_id_card_fields(lines)
                if result.complete:
                    return result
                best = self._pick_better(best, result)
            return best
        finally:
            image.close()

    def _decode_and_resize(self, image_bytes: bytes) -> Image.Image:
        if not image_bytes:
            raise InvalidImageError("上传图片为空")
        if len(image_bytes) > self._settings.max_bytes:
            raise InvalidImageError("图片大小超出限制")
        try:
            with Image.open(io.BytesIO(image_bytes)) as raw:
                # 处理手机拍照 EXIF 旋转标记，并统一转为 RGB
                oriented = ImageOps.exif_transpose(raw)
                rgb = oriented.convert("RGB")
        except (UnidentifiedImageError, OSError, ValueError) as exc:
            raise InvalidImageError("无法解析上传的图片格式") from exc

        width, height = rgb.size
        max_side = self._settings.max_side
        if max(width, height) > max_side:
            scale = max_side / float(max(width, height))
            resized = rgb.resize(
                (max(1, int(round(width * scale))), max(1, int(round(height * scale)))),
                Image.Resampling.LANCZOS,
            )
            rgb.close()
            return resized
        return rgb

    def _run_ocr(self, image: Image.Image) -> list[OcrLine]:
        # RapidOCR 内部按 BGR ndarray 推理，RGB 转 BGR 可避免红蓝通道反转影响识别率
        arr = np.asarray(image)[:, :, ::-1].copy()
        result, _ = self._ocr(arr)
        if not result:
            return []
        lines: list[OcrLine] = []
        for item in result:
            if not item or len(item) < 2:
                continue
            box = item[0]
            text = str(item[1] or "").strip()
            score = float(item[2]) if len(item) >= 3 and item[2] is not None else 1.0
            if text:
                lines.append(OcrLine(text=text, score=score, box=box))
        return lines

    @staticmethod
    def _pick_better(current: ExtractedIdCard, incoming: ExtractedIdCard) -> ExtractedIdCard:
        if incoming.complete:
            return incoming
        if current.complete:
            return current
        # 优先保留带合法身份证号的结果，同时尽量合并不同角度识别到的字段
        name = current.name or incoming.name
        id_card_no = current.id_card_no or incoming.id_card_no
        return ExtractedIdCard(name=name, id_card_no=id_card_no)


def create_engine(settings: Settings) -> Optional[IdCardOcrEngine]:
    logger.info("正在初始化 RapidOCR (ONNX Runtime) 引擎...")
    engine = IdCardOcrEngine(settings)
    logger.info("RapidOCR 引擎初始化完成")
    return engine
