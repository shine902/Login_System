"""身份证姓名与号码提取单元测试。"""

from app.extractor import (
    OcrLine,
    extract_id_card_fields,
    is_plausible_name,
    is_valid_id_card,
    looks_like_back_side,
)


def _box(x0: float, y0: float, x1: float, y1: float):
    return [[x0, y0], [x1, y0], [x1, y1], [x0, y1]]


def test_id_card_validator_gb11643():
    assert is_valid_id_card("11010519491231002X")
    assert is_valid_id_card("11010519491231002x")
    assert is_valid_id_card("110105491231002")
    assert not is_valid_id_card("110105194912310021")  # 校验位错误
    assert not is_valid_id_card("11010519490231002X")  # 非法日期 2月31日
    assert not is_valid_id_card("12345")


def test_extracts_standard_inline_layout():
    lines = [
        OcrLine("姓名 张三", box=_box(40, 40, 220, 75)),
        OcrLine("性别 男  民族 汉", box=_box(40, 95, 280, 125)),
        OcrLine("出生 1949 年 12 月 31 日", box=_box(40, 145, 340, 175)),
        OcrLine("住址 北京市朝阳区某某路1号", box=_box(40, 200, 380, 230)),
        OcrLine("公民身份号码 11010519491231002X", box=_box(40, 320, 520, 355)),
    ]
    result = extract_id_card_fields(lines)
    assert result.name == "张三"
    assert result.id_card_no == "11010519491231002X"
    assert result.complete


def test_extracts_name_by_right_neighbor_box_and_does_not_pick_gender():
    lines = [
        OcrLine("姓名", box=_box(40, 40, 100, 70)),
        OcrLine("李四", box=_box(120, 42, 200, 72)),
        OcrLine("性别", box=_box(40, 95, 100, 125)),
        OcrLine("男", box=_box(120, 95, 150, 125)),
        OcrLine("公民身份号码", box=_box(40, 320, 210, 350)),
        OcrLine("11010519491231002X", box=_box(230, 320, 520, 350)),
    ]
    result = extract_id_card_fields(lines)
    assert result.name == "李四"
    assert result.id_card_no == "11010519491231002X"


def test_extracts_name_when_label_missed_using_gender_anchor():
    lines = [
        OcrLine("王小明", box=_box(118, 42, 220, 72)),
        OcrLine("性别 男", box=_box(40, 100, 180, 130)),
        OcrLine("民族 汉", box=_box(210, 100, 320, 130)),
        OcrLine("11010519491231002X", box=_box(220, 320, 520, 350)),
    ]
    result = extract_id_card_fields(lines)
    assert result.name == "王小明"
    assert result.id_card_no == "11010519491231002X"


def test_supports_ethnic_minority_long_name():
    assert is_plausible_name("迪丽热巴·迪力木拉提")
    lines = [
        OcrLine("姓名 迪丽热巴.迪力木拉提", box=_box(40, 40, 360, 72)),
        OcrLine("性别 女 民族 维吾尔", box=_box(40, 100, 320, 130)),
        OcrLine("11010519491231002X", box=_box(220, 320, 520, 350)),
    ]
    result = extract_id_card_fields(lines)
    assert result.name == "迪丽热巴·迪力木拉提"


def test_repairs_confused_characters_only_when_checksum_passes():
    # 将 11010519491231002X 中的 0 误读为 O、1 误读为 I
    lines = [
        OcrLine("姓名 张三"),
        OcrLine("公民身份号码 I1O1O519491231OO2x"),
    ]
    result = extract_id_card_fields(lines)
    assert result.id_card_no == "11010519491231002X"

    # 校验位不通过时绝不胡乱填充
    bad_lines = [
        OcrLine("姓名 张三"),
        OcrLine("公民身份号码 110105194912310021"),
    ]
    bad_result = extract_id_card_fields(bad_lines)
    assert bad_result.name == "张三"
    assert bad_result.id_card_no == ""


def test_merges_split_id_card_fragments_on_same_row():
    lines = [
        OcrLine("姓名 赵六", box=_box(40, 40, 180, 70)),
        OcrLine("110105194912", box=_box(200, 320, 380, 350)),
        OcrLine("31002X", box=_box(385, 321, 500, 351)),
    ]
    result = extract_id_card_fields(lines)
    assert result.name == "赵六"
    assert result.id_card_no == "11010519491231002X"


def test_ignores_back_side_of_id_card():
    lines = [
        OcrLine("中华人民共和国"),
        OcrLine("居民身份证"),
        OcrLine("签发机关"),
        OcrLine("南京市公安局玄武分局"),
        OcrLine("有效期限"),
        OcrLine("2014.05.25-2024.05.25"),
    ]
    assert looks_like_back_side(lines)
    result = extract_id_card_fields(lines)
    assert result.empty

