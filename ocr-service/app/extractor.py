"""中国大陆居民身份证「姓名 + 身份证号」字段提取与 GB 11643-1999 校验。"""

from __future__ import annotations

import re
from dataclasses import dataclass
from datetime import date, datetime, timedelta, timezone
from typing import Iterable, Optional, Sequence

CN_TZ = timezone(timedelta(hours=8))

WEIGHTS = (7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2)
CHECK_CODES = "10X98765432"

ID18_EXACT_RE = re.compile(r"(?<![0-9])([1-9]\d{5}(?:18|19|20)\d{2}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\d|3[01])\d{3}[\dXx])(?![0-9Xx])")
ID18_FUZZY_RE = re.compile(r"(?<![0-9A-Za-z])([1-9Il|][0-9OQoDIl|ZzSsB]{16}[0-9XxOQoDIl|ZzSsB])(?![0-9A-Za-z])")
ID15_RE = re.compile(r"(?<![0-9])([1-9]\d{7}(?:0[1-9]|1[0-2])(?:0[1-9]|[12]\d|3[01])\d{3})(?![0-9Xx])")

NAME_LABEL_INLINE_RE = re.compile(
    r"(?:姓\s*名|名\s*字)\s*[:：]?\s*([\u4e00-\u9fa5·•・\.．]{2,20}?)(?=\s|性\s*别|民\s*族|出\s*生|住\s*址|公\s*民|身\s*份|$)"
)
PURE_NAME_RE = re.compile(r"^[\u4e00-\u9fa5]+(?:·[\u4e00-\u9fa5]+)*$")
FORBIDDEN_NAME_WORDS = (
    "姓名", "名字", "性别", "民族", "出生", "住址", "公民", "身份",
    "号码", "居民", "中华", "人民", "共和国", "签发", "机关", "有效", "期限",
    "汉族", "公安", "分局", "派出所", "市局", "县局",
)
BACK_SIDE_MARKERS = ("签发机关", "有效期限")
FRONT_SIDE_MARKERS_RE = re.compile(r"姓\s*名|性\s*别|民\s*族|出\s*生|住\s*址|公\s*民|身\s*份\s*号\s*码")
EXACT_FORBIDDEN_NAMES = {"男", "女", "汉", "回", "满", "蒙", "藏", "维"}

DIGIT_CONFUSION = str.maketrans({
    "O": "0", "o": "0", "Q": "0", "D": "0",
    "I": "1", "l": "1", "|": "1",
    "Z": "2", "z": "2",
    "S": "5", "s": "5",
    "B": "8",
})


@dataclass(frozen=True)
class OcrLine:
    text: str
    score: float = 1.0
    box: Optional[Sequence[Sequence[float]]] = None

    @property
    def x_min(self) -> float:
        return min(p[0] for p in self.box) if self.box else 0.0

    @property
    def x_max(self) -> float:
        return max(p[0] for p in self.box) if self.box else 0.0

    @property
    def y_min(self) -> float:
        return min(p[1] for p in self.box) if self.box else 0.0

    @property
    def y_max(self) -> float:
        return max(p[1] for p in self.box) if self.box else 0.0

    @property
    def cx(self) -> float:
        return (self.x_min + self.x_max) / 2.0

    @property
    def cy(self) -> float:
        return (self.y_min + self.y_max) / 2.0

    @property
    def height(self) -> float:
        return max(1.0, self.y_max - self.y_min) if self.box else 1.0


@dataclass(frozen=True)
class ExtractedIdCard:
    name: str
    id_card_no: str

    @property
    def complete(self) -> bool:
        return bool(self.name and self.id_card_no)

    @property
    def empty(self) -> bool:
        return not self.name and not self.id_card_no


def normalize_id_card(raw: str) -> str:
    return re.sub(r"[^0-9Xx]", "", raw or "").upper()


def _is_valid_birthday(ymd: str) -> bool:
    if len(ymd) != 8 or not ymd.isdigit():
        return False
    year, month, day = int(ymd[0:4]), int(ymd[4:6]), int(ymd[6:8])
    if year < 1900:
        return False
    try:
        born = date(year, month, day)
    except ValueError:
        return False
    return born <= datetime.now(CN_TZ).date()


def is_valid_id_card(raw: str) -> bool:
    code = normalize_id_card(raw)
    if len(code) == 15:
        return code.isdigit() and _is_valid_birthday("19" + code[6:12])
    if len(code) != 18 or not code[:17].isdigit():
        return False
    if not _is_valid_birthday(code[6:14]):
        return False
    total = sum(int(code[i]) * WEIGHTS[i] for i in range(17))
    return CHECK_CODES[total % 11] == code[17]


def _repair_fuzzy_id18(raw: str) -> str:
    if len(raw) != 18:
        return ""
    body = raw[:17].translate(DIGIT_CONFUSION)
    last = raw[17].upper()
    if last != "X":
        last = last.translate(DIGIT_CONFUSION)
    candidate = body + last
    return candidate if is_valid_id_card(candidate) else ""


def clean_name(raw: str) -> str:
    text = (raw or "").strip()
    text = re.sub(r"^(?:姓\s*名|名\s*字)\s*[:：]?\s*", "", text)
    text = re.sub(r"(?:性\s*别|民\s*族|出\s*生|住\s*址|公\s*民).*$", "", text)
    text = re.sub(r"\s+", "", text)
    text = re.sub(r"[•・\.．]+", "·", text)
    text = text.strip("·")
    return text


def is_plausible_name(value: str) -> bool:
    if not value or len(value) < 2 or len(value) > 15:
        return False
    if value in EXACT_FORBIDDEN_NAMES:
        return False
    if any(word in value for word in FORBIDDEN_NAME_WORDS):
        return False
    return bool(PURE_NAME_RE.match(value))


def _sort_lines(lines: Sequence[OcrLine]) -> list[OcrLine]:
    if not lines or any(line.box is None for line in lines):
        return list(lines)
    return sorted(lines, key=lambda item: (item.cy, item.x_min))


def _row_merged_texts(lines: Sequence[OcrLine]) -> list[str]:
    """合并同一行的相邻识别框，兼容身份证号或标签被切分为多个框的情况。"""
    if not lines:
        return []
    if any(line.box is None for line in lines):
        return [line.text for line in lines]

    rows: list[list[OcrLine]] = []
    for line in sorted(lines, key=lambda item: (item.cy, item.x_min)):
        placed = False
        for row in rows:
            anchor = row[0]
            tolerance = max(anchor.height, line.height) * 0.65
            if abs(line.cy - anchor.cy) <= tolerance:
                row.append(line)
                placed = True
                break
        if not placed:
            rows.append([line])

    merged: list[str] = []
    for row in rows:
        row.sort(key=lambda item: item.x_min)
        merged.append(" ".join(item.text.strip() for item in row if item.text.strip()))
    return merged


def extract_id_card(lines: Sequence[OcrLine]) -> str:
    candidates_text: list[str] = []
    for line in lines:
        if line.text:
            candidates_text.append(line.text)
            candidates_text.append(re.sub(r"\s+", "", line.text))
    for merged in _row_merged_texts(lines):
        candidates_text.append(merged)
        candidates_text.append(re.sub(r"\s+", "", merged))
    candidates_text.append("".join(re.sub(r"\s+", "", line.text) for line in lines if line.text))

    # 1. 精确 18 位匹配并过校验位
    for text in candidates_text:
        for match in ID18_EXACT_RE.finditer(text):
            candidate = normalize_id_card(match.group(1))
            if is_valid_id_card(candidate):
                return candidate

    # 2. 受控易混淆字符纠错（必须通过 GB 11643-1999 校验位 + 合法生日才接受）
    for text in candidates_text:
        for match in ID18_FUZZY_RE.finditer(text):
            repaired = _repair_fuzzy_id18(match.group(1))
            if repaired:
                return repaired

    # 3. 15 位旧版身份证兜底
    for text in candidates_text:
        for match in ID15_RE.finditer(text):
            candidate = normalize_id_card(match.group(1))
            if is_valid_id_card(candidate):
                return candidate

    return ""


def _extract_name_inline(texts: Iterable[str]) -> str:
    for text in texts:
        match = NAME_LABEL_INLINE_RE.search(text)
        if match:
            candidate = clean_name(match.group(1))
            if is_plausible_name(candidate):
                return candidate
    return ""


def _extract_name_by_geometry(lines: Sequence[OcrLine]) -> str:
    if not lines or any(line.box is None for line in lines):
        return ""

    # 策略 A：找「姓名」标签框同一水平行右侧紧邻的框
    name_labels = [
        line for line in lines
        if re.fullmatch(r"姓\s*名[:：]?", line.text.strip())
    ]
    for label in name_labels:
        right_candidates: list[tuple[float, str]] = []
        for other in lines:
            if other is label:
                continue
            if abs(other.cy - label.cy) > max(label.height, other.height) * 0.9:
                continue
            if other.x_min < label.x_max - label.height * 0.6:
                continue
            candidate = clean_name(other.text)
            if is_plausible_name(candidate):
                right_candidates.append((other.x_min - label.x_max, candidate))
        if right_candidates:
            right_candidates.sort(key=lambda item: item[0])
            return right_candidates[0][1]

    # 策略 B：当浅色「姓名」标签漏检时，找「性别/民族」框正上方的中文姓名框
    anchor_labels = [
        line for line in lines
        if re.search(r"性\s*别|民\s*族", line.text)
    ]
    for anchor in anchor_labels:
        above_candidates: list[tuple[float, str]] = []
        for other in lines:
            if other is anchor:
                continue
            dy = anchor.cy - other.cy
            if dy <= anchor.height * 0.3 or dy > anchor.height * 3.8:
                continue
            if other.x_min > anchor.x_max + anchor.height * 4.0:
                continue
            candidate = clean_name(other.text)
            if is_plausible_name(candidate):
                above_candidates.append((dy, candidate))
        if above_candidates:
            above_candidates.sort(key=lambda item: item[0])
            return above_candidates[0][1]

    return ""


def extract_name(lines: Sequence[OcrLine]) -> str:
    ordered = _sort_lines(lines)
    merged_rows = _row_merged_texts(ordered)

    # 1. 同行包含「姓名 XXX」（优先原始行，再检查按行合并结果）
    found = _extract_name_inline([line.text for line in ordered] + merged_rows)
    if found:
        return found

    # 2. 坐标框空间定位
    found = _extract_name_by_geometry(ordered)
    if found:
        return found

    # 3. 顺序兜底：「姓名」独占一行，下一行即姓名
    texts = [line.text.strip() for line in ordered if line.text and line.text.strip()]
    for idx, text in enumerate(texts):
        if re.fullmatch(r"姓\s*名[:：]?", text) and idx + 1 < len(texts):
            candidate = clean_name(texts[idx + 1])
            if is_plausible_name(candidate):
                return candidate

    # 4. 末级兜底：仅当画面包含正面特征字段（性别/民族/出生/住址）时，才取其前方首个合法中文姓名
    has_front_anchor = any(FRONT_SIDE_MARKERS_RE.search(text) for text in texts)
    if has_front_anchor:
        for text in texts:
            if re.search(r"性\s*别|民\s*族|出\s*生|住\s*址", text):
                break
            candidate = clean_name(text)
            if is_plausible_name(candidate):
                return candidate

    return ""


def looks_like_back_side(lines: Sequence[OcrLine]) -> bool:
    """判断是否拍成了身份证背面（国徽面），避免无效旋转重试。"""
    joined = "".join(re.sub(r"\s+", "", line.text) for line in lines if line.text)
    if not joined:
        return False
    has_back = any(marker in joined for marker in BACK_SIDE_MARKERS)
    has_front = bool(FRONT_SIDE_MARKERS_RE.search(joined))
    return has_back and not has_front


def extract_id_card_fields(lines: Sequence[OcrLine]) -> ExtractedIdCard:
    return ExtractedIdCard(
        name=extract_name(lines),
        id_card_no=extract_id_card(lines),
    )
