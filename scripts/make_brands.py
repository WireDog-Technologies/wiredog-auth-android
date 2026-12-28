"""Puts the site logos from the iOS asset catalog into one file the app reads: `slug<TAB>path data`.

Usage: python scripts/make_brands.py <path to Brands.xcassets>
"""
import pathlib
import re
import sys

NUMBER = re.compile(r"[\s,]*([+-]?(?:\d*\.\d+|\d+\.?)(?:[eE][+-]?\d+)?)")
FLAG = re.compile(r"[\s,]*([01])")


def space_arcs(segment):
    """SVG lets an arc's two flags run into the next number ("00-4.8"); Android reads that as one number."""
    command, rest, values, at = segment[0], segment[1:], [], 0
    while rest[at:].strip(" ,\t\r\n"):
        match = (FLAG if len(values) % 7 in (3, 4) else NUMBER).match(rest, at)
        assert match, f"unreadable arc: {segment}"
        values.append(match[1])
        at = match.end()
    assert len(values) % 7 == 0, f"unreadable arc: {segment}"
    return command + " ".join(values)


source = pathlib.Path(sys.argv[1])
lines = []
for svg in sorted(source.glob("brand-*.imageset/*.svg")):
    text = svg.read_text(encoding="utf-8")
    paths = re.findall(r'<path[^>]*?\sd="([^"]+)"', text)
    assert paths and 'viewBox="0 0 24 24"' in text, f"unexpected logo: {svg}"
    data = re.sub(r"[aA][^a-df-zA-DF-Z]*", lambda m: space_arcs(m[0]), " ".join(paths))
    lines.append(f"{svg.stem}\t{data}")
target = pathlib.Path(__file__).resolve().parent.parent / "app/src/main/assets/brands.tsv"
target.write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")
print(len(lines), "logos")
