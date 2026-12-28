#!/usr/bin/env python3
"""Keep configuration, persistence and layout independent of the live Android window host."""
from pathlib import Path
import re
import sys

root = Path(__file__).resolve().parents[1] / 'app/src/main/java/cn/paperfly/workbench'
errors = []
sources = {}
android_storage = {
    'android.content.Context', 'android.content.SharedPreferences', 'android.util.AtomicFile',
    'android.os.Handler', 'android.os.Looper',
}
pure_java = {
    'DiagnosticRedactor.java', 'FreeformGestureExclusion.java', 'LiveStageCleanup.java',
    'PlatformCapabilities.java', 'SecureWindowPolicy.java', 'ShellV2Result.java',
    'StylusInputPolicy.java', 'SyncScrollPolicy.java', 'PairSync.java', 'TouchScrollGesture.java', 'SplitEmphasis.java', 'SplitDrop.java',
    'DesktopSession.java', 'SpatialCanvasSession.java', 'SpatialDisplayPolicy.java', 'SliceGeometry.java', 'SliceSnap.java', 'TransferShelf.java',
    'StageLayout.java', 'StageCornerGesture.java', 'StagePresentation.java', 'StageMenuCustomization.java', 'StageSelection.java', 'WorkspaceModeSpec.java',
    'StageChromePolicy.java', 'StageSettingsSpec.java', 'WindowActionSpec.java', 'DividerActionSpec.java',
    'HyperRibbonSession.java', 'HyperQuickNavMath.java', 'ResizeVeilPolicy.java',
    'CardPlacement.java', 'ParallelSession.java', 'ParallelDividerPlan.java', 'OpenCanvasSession.java', 'OpenCanvasPair.java', 'OpenCanvasLayout.java', 'OpenCanvasPinchGesture.java', 'OpenCanvasPeekGesture.java',
    'OneStepLayout.java', 'OneStepVideo.java', 'OneStepReplacement.java', 'OneStepTrayState.java', 'OneStepSharePolicy.java',
    'TransferPolicy.java', 'TransferDelivery.java', 'ContentGrabPolicy.java',
    'StageReenterPolicy.java', 'StageRefreshRatePolicy.java', 'SceneDiagnosticsQueue.java', 'PreviewCopy.java', 'ScreenOffPolicy.java', 'PlayerBrightness.java', 'StandaloneWatchPolicy.java',
    'RailLazyLoadPolicy.java', 'CardSession.java', 'PaneLayout.java', 'WindowLoadQueue.java',
    'ScreenOnPolicy.java', 'HomeLayout.java', 'RailRadialMenuLayout.java',
    'WindowCanvasPolicy.java', 'ImeCanvasCompat.java', 'TaskHandoff.java',
    'TaskTerminationPolicy.java', 'DesktopClosePolicy.java', 'DesktopTaskManager.java', 'TaskRestore.java', 'EntryRoute.java', 'AdbEndpointIdentity.java',
    'AdbEndpointCatalog.java', 'AdbPrerequisites.java', 'RootActivationPolicy.java',
    'DockModel.java', 'MultitouchGesture.java', 'BridgeSource.java', 'ShizukuAccess.java',
    'InputFocusGate.java', 'LiveKeyCoordinator.java', 'LiveLaunchPolicy.java', 'AppLockPolicy.java',
    'CrossAppLaunchPolicy.java', 'ExternalTaskActivationPolicy.java', 'NotificationRoutes.java', 'AppCapabilitySignals.java', 'AppCapabilityProfiler.java',
    'ViewportPlanner.java', 'AppSearchIndex.java', 'AppPickerLayout.java', 'RotationHysteresisPolicy.java',
    'AppOrientationPolicy.java', 'LiveTouchQueue.java', 'LiveTouchTracker.java',
    'ActivityProbePolicy.java', 'PowerMonitorPolicy.java', 'StageReclaimPolicy.java',
    'QuickSettingsTilePolicy.java', 'WorkbenchUriPolicy.java', 'WorkbenchUriDispatch.java', 'DesktopGesture.java', 'GestureEntry.java', 'CornerEntryPolicy.java', 'DesktopTouchPanel.java', 'LiveCanvasPolicy.java', 'LiveMirrorPolicy.java',
    'ExternalDisplayPolicy.java', 'ExternalOutput.java', 'TrackpadEngine.java', 'TrackpadPointer.java', 'TrackpadScroll.java', 'ExternalInputCodec.java',
}
for path in sorted(root.rglob('*.java')):
    rel = path.relative_to(root)
    sources[rel] = path.read_text()
    imports = re.findall(r'^import\s+([\w.]+);', sources[rel], re.MULTILINE)
    for dependency in imports:
        if dependency.startswith('rikka.shizuku.') and rel.parts[0] != 'activation':
            errors.append(f'{rel}: Shizuku SDK is only allowed in activation/')
        if rel.parts[0] == 'model':
            allowed = dependency.startswith(('java.', 'cn.paperfly.workbench.model.'))
        elif rel.parts[0] == 'data':
            allowed = dependency.startswith(('java.', 'org.json.', 'cn.paperfly.workbench.model.',
                                              'cn.paperfly.workbench.data.')) or dependency in android_storage
        elif path.name in pure_java:
            allowed = dependency.startswith(('java.', 'cn.paperfly.workbench.model.'))
        else:
            continue
        if not allowed:
            errors.append(f'{rel}: invalid layer dependency {dependency}')

for name in ['MainActivity.java', 'StageActivity.java']:
    text = (root / name).read_text()
    if re.search(r'\.(?:get|put)String\("components"', text):
        errors.append(f'{name}: legacy component storage bypasses WorkspaceRepository')

main_text = (root / 'MainActivity.java').read_text()
on_start = re.search(r'protected void onStart\(\)\{.*?\n    \}', main_text, re.DOTALL)
if on_start is not None and 'StageActivity.closeForLaunch()' in on_start.group(0):
    errors.append('MainActivity.java: onStart must not close a retained Stage session')
stage_text = (root / 'StageActivity.java').read_text()
if re.search(r'onTrimMemory\(int level\)\{[^}]*TRIM_MEMORY_BACKGROUND', stage_text):
    errors.append('StageActivity.java: ordinary background trim must not end the retained session')

manifest = (root.parents[3] / 'AndroidManifest.xml').read_text()
main_activity = re.search(r'<activity\s+android:name="\.MainActivity"(.*?)</activity>', manifest, re.DOTALL)
if main_activity is None or 'android.intent.category.LAUNCHER' not in main_activity.group(1):
    errors.append('AndroidManifest.xml: MainActivity must be the direct desktop entry')
if 'android:name=".LauncherActivity"' in manifest:
    errors.append('AndroidManifest.xml: remove the noHistory launcher trampoline')
stage_activity = re.search(r'<activity\s+android:name="\.StageActivity"[^>]*', manifest)
if stage_activity is None or 'android:launchMode="singleTask"' not in stage_activity.group(0) or 'android:taskAffinity=".stage"' not in stage_activity.group(0):
    errors.append('AndroidManifest.xml: StageActivity must stay in its own singleTask affinity for warm recovery')

close_method = re.search(r'private void remove\(AppWindow w\)\{.*?\n    \}', stage_text, re.DOTALL)
if close_method is None:
    errors.append('StageActivity.java: remove(AppWindow) is missing')
else:
    close_code = re.sub(r'/\*.*?\*/', '', close_method.group(0), flags=re.DOTALL)
    close_code = re.sub(r'//.*', '', close_code)
    if 'DesktopClosePolicy' not in close_code or 'detachWindow(w,false)' not in close_code:
        errors.append('StageActivity.java: remove(AppWindow) must dispatch through DesktopClosePolicy')
    if 'returnWindowToSystem' in close_code and 'DesktopClosePolicy.RETURN_TO_SYSTEM' not in close_code:
        errors.append('StageActivity.java: returnWindowToSystem must be gated by DesktopClosePolicy.RETURN_TO_SYSTEM')
connect_method = re.search(r'private void connect\(\)\{.*?\n    \}', stage_text, re.DOTALL)
if connect_method is None or 'activateAutomatically()' not in connect_method.group(0):
    errors.append('StageActivity.java: connect() must auto-reactivate Shizuku before leaving on bridge death')
if 'LiveTaskTermination.forceStopPackage' not in stage_text or 'desktopProcessSnapshot()' not in stage_text:
    errors.append('StageActivity.java: task manager must sample via the privileged binder and reuse the shared force-stop channel')
if 'WorkbenchService.run("/system/bin/top"' in stage_text or 'WorkbenchService.run("/system/bin/top"' in sources.get(Path('DesktopTaskManagerPanel.java'), ''):
    errors.append('PC desktop task manager must never run top in the host app process; use IWorkbenchService.desktopProcessSnapshot')
aidl = (root.parents[3] / 'aidl/cn/paperfly/workbench/IWorkbenchService.aidl').read_text()
service_code = sources.get(Path('WorkbenchService.java'), '')
if not re.search(r'Bundle desktopProcessSnapshot\(\)\s*=\s*60\s*;', aidl):
    errors.append('IWorkbenchService.aidl: desktopProcessSnapshot must keep transaction id 60')
if not re.search(r'boolean desktopForceStop\(String packageName, int userId\)\s*=\s*61\s*;', aidl):
    errors.append('IWorkbenchService.aidl: desktopForceStop must keep transaction id 61')
for token in ('checkCaller()', 'PACKAGE_NAME.matcher(packageName)', 'WORKBENCH_PACKAGE.equals(packageName)', 'userId < 0'):
    if token not in service_code:
        errors.append(f'WorkbenchService.java: privileged whitelist guard missing {token}')
panel_code = sources.get(Path('DesktopTaskManagerPanel.java'), '')
intervals = [int(m) for m in re.findall(r'postDelayed\(this::refresh,\s*(\d+)\)', panel_code)]
if not intervals or min(intervals) < 2000:
    errors.append('DesktopTaskManagerPanel.java: privileged process sampling must not poll faster than 2000ms')

from public_hygiene import check_repo as check_public_hygiene
errors.extend(check_public_hygiene(Path(__file__).resolve().parents[1]))

# Report generation must never change the result of the boundary checks.
try:
    from architecture_health import write_report
    report = write_report(Path(__file__).resolve().parents[1], sources, errors)
    print(f'架构健康图已刷新  {report}')
except Exception as exc:
    print(f'架构健康图未刷新，旧图可能已过期  {exc}', file=sys.stderr)

if errors:
    print('\n'.join(errors), file=sys.stderr)
    sys.exit(1)
print('Architecture boundaries passed: model, storage, layout and legacy persistence access.')
