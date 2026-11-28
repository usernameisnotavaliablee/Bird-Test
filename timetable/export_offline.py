#!/usr/bin/env python3
"""Convert already-saved personal timetable JSON into a local import file."""

import argparse
import json
from pathlib import Path

from query import demo_responses, normalize_schedule


def main() -> None:
    parser = argparse.ArgumentParser(description="将本人已保存的周课表转为离线导入格式")
    parser.add_argument("week", nargs="*", type=Path, help="每个文件是一周的课表 JSON")
    parser.add_argument("--demo", action="store_true", help="输出虚构课表")
    args = parser.parse_args()
    if args.demo == bool(args.week):
        parser.error("提供周课表文件，或使用 --demo")

    weeks = []
    seen = set()
    for path in args.week or [None]:
        try:
            raw = demo_responses()[0][1] if path is None else json.loads(path.read_text(encoding="utf-8-sig"))
            if not isinstance(raw, dict) or not {"xn", "xq", "zc", "maxjc"} <= raw.keys():
                raise ValueError("缺少学期、周次或节次")
            week = normalize_schedule(raw)
            identifier = (week["semester"], int(week["week"]))
            if not identifier[0] or not 1 <= identifier[1] <= 60:
                raise ValueError("学期或周次无效")
            if identifier in seen:
                raise ValueError("同一学期和周次出现两次")
        except (OSError, ValueError, TypeError, AttributeError) as error:
            parser.error(f"{path or '样例'}：{error}")
        seen.add(identifier)
        weeks.append(week)

    print(json.dumps({"weeks": weeks}, ensure_ascii=False))


if __name__ == "__main__":
    main()
