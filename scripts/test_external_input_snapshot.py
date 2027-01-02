import json
import unittest
from unittest.mock import patch

import external_input_snapshot as probe


class ExternalInputSnapshotTest(unittest.TestCase):
    def test_distinguish_system_mouse_editor_and_phone_keyboard(self):
        state = probe.snapshot("""
  Device 21: Private receiver
    Descriptor: PRIVATE
    Motion Ranges:
      X: source=MOUSE, min=0.000, max=1599.000, flat=0.000
      Y: source=MOUSE, min=0.000, max=899.000, flat=0.000
    Cursor Input Mapper:
      DisplayId: 2
    Keyboard Input Mapper:
      DisplayId: 0
  Device 22: Private keyboard
    Keyboard Input Mapper:
      DisplayId: 0
      Pointer Display ID: 2
          MouseCursorController:
            viewport: Viewport EXTERNAL: displayId=2, uniqueId=PRIVATE, logicalFrame=[0, 0, 1600, 900]
          OtherController:
            viewport: Viewport VIRTUAL: displayId=4, logicalFrame=[0, 0, 950, 506]
  FocusedDisplayId: 4
""", """
    mCurClient=ClientState{PRIVATE mSelfReportedDisplayId=4}
    mBoundToMethod=true
  mInputStarted=false mInputViewStarted=false
      mCurTokenDisplayId=0
      mDisplayIdToShowIme=0
      mInputShown=true
    targetWin=PRIVATE targetDisplayId=12
""", """
  Display: mDisplayId=0 (organized)
    init=1080x2400 420dpi base=2560x1800 320dpi cur=2560x1800
  overrideConfig={sw900dp 320dpi land}
      overrideConfig={480dpi}
  Display: mDisplayId=4 (organized)
    init=950x506 213dpi cur=950x506
  overrideConfig={sw380dp 213dpi}
""", """
  Window #0 Window{PRIVATE u0 InputMethod}:
    mDisplayId=0 mSession=PRIVATE
    mIsImWindow=true mIsWallpaper=false
    mFullConfiguration={320dpi}
    mLastReportedConfiguration={420dpi land}
    isVisible=true
  Window #1 Window{PRIVATE}:
    mDisplayId=4
    mIsImWindow=false
    isVisible=true
""")
        self.assertEqual([dict(display=2, maxX=1599, maxY=899)], state["mice"])
        self.assertEqual([2], state["pointerDisplays"])
        self.assertEqual([dict(display=2, frame=[0, 0, 1600, 900])], state["pointerViewports"])
        self.assertEqual(4, state["focusDisplay"])
        self.assertEqual(4, state["clientDisplay"])
        self.assertTrue(state["imeBound"])
        self.assertFalse(state["inputStarted"])
        self.assertEqual(0, state["imeTokenDisplay"])
        self.assertEqual(0, state["imeRequestedDisplay"])
        self.assertTrue(state["inputShown"])
        self.assertEqual([dict(display=0, dpi=320, reportedDpi=420, visible=True)], state["imeWindows"])
        self.assertEqual(dict(display=0, size=[2560, 1800], dpi=320), state["displays"][0])
        self.assertEqual(213, state["displays"][1]["dpi"])
        self.assertNotIn("PRIVATE", json.dumps(state))
        self.assertNotIn("Private", json.dumps(state))

    def test_absent_and_conflicting_fields_never_default_to_phone(self):
        state = probe.snapshot("  Device 2: Unknown\n    Cursor Input Mapper:\n      DisplayId: -1\n",
                               "mCurTokenDisplayId=0\nmCurTokenDisplayId=4\n", "", "")
        self.assertIsNone(state["mice"][0]["display"])
        self.assertIsNone(state["focusDisplay"])
        self.assertIsNone(state["imeTokenDisplay"])
        self.assertIsNone(state["clientDisplay"])
        self.assertIsNone(state["imeBound"])
        self.assertIsNone(state["inputStarted"])
        self.assertIsNone(state["inputShown"])
        self.assertEqual([], state["imeWindows"])

    def test_conflicting_profiles_do_not_supply_an_active_editor(self):
        state = probe.snapshot("", """
  mUserDataRepository:
    UserData{0}
      mCurClient=ClientState{mSelfReportedDisplayId=0}
      mBoundToMethod=false
      mInputStarted=false
      mInputShown=false
    UserData{10}
      mCurClient=ClientState{mSelfReportedDisplayId=4}
      mBoundToMethod=true
      mInputStarted=true
      mInputShown=true
""", "", "")
        for field in ("clientDisplay", "imeBound", "inputStarted", "inputShown"):
            self.assertIsNone(state[field], field)

    def test_adb_failure_is_redacted_and_never_retries_another_device(self):
        with patch("sys.argv", ["snapshot", "--serial", "test-device"]), \
                patch("subprocess.check_output", side_effect=OSError("PRIVATE")) as read, \
                patch("sys.stderr") as err:
            self.assertEqual(2, probe.main())
            self.assertEqual(1, read.call_count)
            self.assertEqual(["adb", "-s", "test-device", "shell", "dumpsys", "input"], read.call_args.args[0])
            self.assertNotIn("PRIVATE", str(err.write.call_args_list))
