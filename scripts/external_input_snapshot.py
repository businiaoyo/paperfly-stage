"""One read-only snapshot of display routing. Never print or persist raw Android dumps."""
import argparse
import json
import re
import subprocess
import sys


def single(pattern, dump):
    # Multiple users or conflicting records are not evidence for one active route.
    values = set(re.findall(pattern, dump, re.MULTILINE))
    if len(values) != 1:
        return None
    value = values.pop()
    if value in ("true", "false"):
        return value == "true"
    return int(value)


def snapshot(inputs, ime, screens, windows):
    displays = []
    for block in re.split(r"^ *Display: mDisplayId=(?=\d+)", screens, flags=re.MULTILINE)[1:]:
        size = re.search(r"^ *init=.*?\bcur=(\d+)x(\d+)\b", block, re.MULTILINE)
        # Only the display's own configuration. Nested activities can have overrides.
        density = single(r"^  overrideConfig=\{[^\n]*?\b(\d+)dpi\b", block)
        displays.append(dict(
            display=int(re.match(r"\d+", block)[0]),
            size=list(map(int, size.groups())) if size else None,
            dpi=density))
    # Check the actual IME window too. A floating/extract keyboard may have no
    # bottom inset, and the requested/token display alone does not prove visibility.
    ime_windows = []
    for block in re.split(r"^  Window #\d+ Window\{", windows, flags=re.M)[1:]:
        if not re.search(r"^ +mIsImWindow=true\b", block, re.M):
            continue
        ime_windows.append(dict(
            display=single(r"^ +mDisplayId=(\d+)\b", block),
            dpi=single(r"^ +mFullConfiguration=\{.*?\b(\d+)dpi\b", block),
            reportedDpi=single(r"^ +mLastReportedConfiguration=\{.*?\b(\d+)dpi\b", block),
            visible=single(r"^ +isVisible=(true|false)\b", block)))
    mice = []
    for block in re.findall(r"^  Device \d+:.*\n((?:    .*\n)+)", inputs, re.MULTILINE):
        if "    Cursor Input Mapper:" not in block:
            continue
        mapper = re.split(r"^    \S", block.split("    Cursor Input Mapper:", 1)[1],
                          maxsplit=1, flags=re.M)[0]
        mice.append(dict(
            display=single(r"^      DisplayId: (\d+) *$", mapper),
            maxX=single(r"^ +X: source=MOUSE, .*?max=(\d+)(?:\.0+)?,", block),
            maxY=single(r"^ +Y: source=MOUSE, .*?max=(\d+)(?:\.0+)?,", block)))
    viewports = []
    for match in re.finditer(
            r"^ +MouseCursorController: *\n +viewport: Viewport .*?\bdisplayId=(\d+),"
            r".*?logicalFrame=\[(-?\d+), *(-?\d+), *(-?\d+), *(-?\d+)\]", inputs, re.M):
        display, *frame = map(int, match.groups())
        viewports.append(dict(display=display, frame=frame))
    return dict(
        displays=displays, mice=mice, imeWindows=ime_windows,
        pointerViewports=viewports,
        pointerDisplays=sorted(set(map(int, re.findall(r"^ *Pointer Display ID: (\d+) *$", inputs, re.M)))),
        focusDisplay=single(r"^ *FocusedDisplayId: (\d+) *$", inputs),
        clientDisplay=single(r"^ *(?:mCurClient|curClient)=ClientState\{.*?\bmSelfReportedDisplayId=(\d+)\b", ime),
        imeBound=single(r"^ *mBoundToMethod=(true|false)\b", ime),
        inputStarted=single(r"^ *mInputStarted=(true|false)\b", ime),
        imeTokenDisplay=single(r"^ *mCurTokenDisplayId=(\d+) *$", ime),
        imeRequestedDisplay=single(r"^ *mDisplayIdToShowIme=(\d+) *$", ime),
        inputShown=single(r"^ *mInputShown=(true|false)\b", ime))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    args = parser.parse_args()

    def read(*service):
        return subprocess.check_output(
            ["adb", "-s", args.serial, "shell", "dumpsys", *service], stderr=subprocess.DEVNULL,
            timeout=8, encoding="utf-8", errors="replace")

    try:
        report = snapshot(read("input"), read("input_method"),
                          read("window", "displays"), read("window", "windows"))
    except (OSError, subprocess.SubprocessError, ValueError):
        print("Cannot collect external input state", file=sys.stderr)
        return 2
    print(json.dumps(report, indent=2))
    return 0 if report["displays"] and report["focusDisplay"] is not None else 2


if __name__ == "__main__":
    sys.exit(main())
