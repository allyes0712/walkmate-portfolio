# Rendering 3D core

This Android library contains the reusable Filament renderer, GLB loader, scene
contract, and basic physics and raycasting code. It does not package app screens,
scene compositions, animal or plant models, or materials.

Add `implementation(project(":rendering3d"))` to the host app. Implement `Scene3D`
in the host app and pass it to `FilamentRenderer`. The GLB loader reads paths from
the `Context` asset manager, so the host app supplies any models referenced by its
scene. Gradle project dependencies bring in Filament transitively. If you copy only
the AAR into another project, add the matching Filament `utils` and `gltfio`
dependencies in that project's Gradle build as well.

Build an AAR with `./gradlew :rendering3d:assembleRelease`.
