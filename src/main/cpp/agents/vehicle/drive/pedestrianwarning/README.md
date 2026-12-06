# Pedestrian warning indicator

**English** | [Русский](README.ru.md)

This module hides the original pedestrian warning OFF indicator in `light`. The QNX daemon owns the setting and sends `vehicleDrivePedestrianWarningHideIcon` to the injected component. The component caches the value in the process, and the agent reads it during the original UI callback.

When the cached value is true, the agent probes the current Screen and indicator, then adds a `Node.Visible=false` source to the verified indicator container. When it changes to false or the agent stops, the agent removes its source and restores the original visibility behavior. Failed removal requires restarting the owner process. A replaced or detached node must be probed again before mutation.

Production entry: `src/agent.cpp`. Backend and ownership probes: `src/backend.cpp`, `src/mask.cpp`, `src/ui_probe*.cpp`, `src/layout.cpp`. Tests are colocated in `tests/`; `tests/agent.cpp` explicitly provides no CAN/lease service. The product `testPwNative` task runs the saved-setting and mask checks. Host checks do not prove OEM rendering.

The release package ships this module: `runQnxPwModuleBuild` compiles it with the QNX SDK, and `generateManifest` adds the agent's `light` target when `-PpwNativeModuleDirectory` names the compiled module. The product release closure performs both steps in every build.

[Developer guide](../../../../../../../../voboost/docs-dev/cluster-pw-visual-observer.md) · [License](../../../../../../../LICENSE)
