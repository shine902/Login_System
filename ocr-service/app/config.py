"""环境变量配置，便于本机开发与 Linux/Docker 生产环境无缝切换。"""

from __future__ import annotations

import os
from dataclasses import dataclass


def _int_env(name: str, default: int, minimum: int = 1) -> int:
    raw = os.getenv(name, "").strip()
    if not raw:
        return default
    try:
        value = int(raw)
    except ValueError:
        return default
    return max(minimum, value)


def _str_env(name: str, default: str = "") -> str:
    return os.getenv(name, default).strip()


@dataclass(frozen=True)
class Settings:
    host: str
    port: int
    max_side: int
    max_bytes: int
    log_level: str
    det_model_path: str
    cls_model_path: str
    rec_model_path: str


def load_settings() -> Settings:
    return Settings(
        host=_str_env("OCR_HOST", "127.0.0.1"),
        port=_int_env("OCR_PORT", 8090, minimum=1),
        max_side=_int_env("OCR_MAX_SIDE", 1280, minimum=320),
        max_bytes=_int_env("OCR_MAX_BYTES", 10 * 1024 * 1024, minimum=64 * 1024),
        log_level=_str_env("OCR_LOG_LEVEL", "INFO").upper(),
        det_model_path=_str_env("OCR_DET_MODEL_PATH", ""),
        cls_model_path=_str_env("OCR_CLS_MODEL_PATH", ""),
        rec_model_path=_str_env("OCR_REC_MODEL_PATH", ""),
    )
