package com.example.chatagent.platform.rendering3d.scene;

import android.content.Context;
import android.opengl.Matrix;
import android.util.Log;

import com.example.chatagent.platform.rendering3d.engine.FilamentContext;
import com.example.chatagent.platform.rendering3d.engine.GlbModelLoader;
import com.google.android.filament.Colors;
import com.google.android.filament.MaterialInstance;
import com.google.android.filament.gltfio.FilamentInstance;
import com.google.android.filament.gltfio.Animator;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 길 뷰(Route View) 전용 Filament 3D 식물 관리자.
 *
 * 지도 위에 실제 3D 식물 성장 모델과 사진 색상 꽃 모델을
 * Filament PBR 실시간 렌더링으로 띄우며 바람에 흔들리는 애니메이션을 제공합니다.
 */
public class Plant3DManager {
    private static final String TAG = "Plant3DManager";
    private static final int HIDE_AFTER_INVALID_FRAMES = 5;

    public static class PlantAnchor {
        public final String id;
        public final String selectionId;
        public final float screenX;
        public final float screenY;
        public final int count;
        public final boolean isSelected;
        public final int color;
        public final boolean hasPhotoColor;
        public final boolean isLandmarkTree;
        public final float scaleMultiplier;
        public final boolean isOnScreen;

        public PlantAnchor(String id, String selectionId, float screenX, float screenY, int count, boolean isSelected, int color, boolean hasPhotoColor, boolean isLandmarkTree, float scaleMultiplier, boolean isOnScreen) {
            this.id = id;
            this.selectionId = selectionId;
            this.screenX = screenX;
            this.screenY = screenY;
            this.count = count;
            this.isSelected = isSelected;
            this.color = color;
            this.hasPhotoColor = hasPhotoColor;
            this.isLandmarkTree = isLandmarkTree;
            this.scaleMultiplier = scaleMultiplier;
            this.isOnScreen = isOnScreen;
        }
    }

    public enum PlantType {
        SOIL_SPROUT,
        SPROUT,
        GRASS,
        BUSH,
        TREE,
        DAISY,
        TULIP
    }

    // Blender-authored nature models share one scale and a ground-centered origin.
    // This is only the common conversion from model units to the Filament scene.
    private static final float NATURE_MODEL_WORLD_SCALE = 100.0f;
    private static final float FLOWER_MODEL_SCALE = 1.18f;
    private static final float GRASS_MODEL_SCALE = 0.72f;

    private static class PlantSlot {
        PlantType type;
        FilamentInstance instance;
        Animator animator;
        float animationDuration;
        String ownerAnchorId;
        Integer appliedFlowerColor;
    }

    private FilamentContext ctx;
    private SceneProjection projection;
    private final List<GlbModelLoader.InstancedGlbModel> instancedModels = new ArrayList<>();
    private final List<PlantSlot> plantPool = new ArrayList<>();
    // Anchor ID와 슬롯을 고정해 지도 이동/목록 순서 변경 시 모델이 서로 바뀌지 않게 한다.
    private final Map<String, PlantSlot> anchorSlots = new HashMap<>();
    private final Map<String, Integer> invalidTransformFrames = new HashMap<>();
    private float plantAnimationTime = 0f;

    private final List<PlantAnchor> activeAnchors = new ArrayList<>();
    private final Object anchorLock = new Object();

    public void setup(
            Context context,
            FilamentContext ctx,
            SceneProjection projection,
            List<PlantAnchor> initialAnchors
    ) {
        this.ctx = ctx;
        this.projection = projection;

        // Allocate a dedicated instance for every initial anchor. A fixed-size
        // pool forced an off-screen instance to be rebound to a newly visible
        // anchor, which looked like a model teleporting across the map.
        Map<PlantType, Set<String>> idsByType = new HashMap<>();
        for (PlantType type : PlantType.values()) {
            idsByType.put(type, new HashSet<>());
        }
        if (initialAnchors != null) {
            for (PlantAnchor anchor : initialAnchors) {
                PlantType type = resolveType(
                        anchor.id,
                        anchor.count,
                        anchor.hasPhotoColor,
                        anchor.isLandmarkTree
                );
                idsByType.get(type).add(anchor.id);
            }
        }

        loadInstancedType(context, PlantType.SOIL_SPROUT, "models/nature/sprout_001.glb", capacityFor(idsByType, PlantType.SOIL_SPROUT), true);
        loadInstancedType(context, PlantType.SPROUT, "models/nature/sprout.glb", capacityFor(idsByType, PlantType.SPROUT), true);
        loadInstancedType(
                context,
                PlantType.GRASS,
                "models/nature/grass.glb",
                capacityFor(idsByType, PlantType.GRASS),
                true
        );
        loadInstancedType(
                context,
                PlantType.BUSH,
                "models/nature/bush.glb",
                capacityFor(idsByType, PlantType.BUSH),
                true
        );
        loadInstancedType(context, PlantType.TREE, "models/nature/tree_round.glb", capacityFor(idsByType, PlantType.TREE));
        loadInstancedType(context, PlantType.DAISY, "models/nature/daisy.glb", capacityFor(idsByType, PlantType.DAISY), true);
        loadInstancedType(context, PlantType.TULIP, "models/nature/tulip.glb", capacityFor(idsByType, PlantType.TULIP), true);

        // 모든 슬롯을 화면 밖으로 초기화
        for (PlantSlot slot : plantPool) {
            hideSlot(slot);
        }

        Log.d(TAG, "Initialized plant pool with " + plantPool.size() + " instances");
    }

    private int capacityFor(Map<PlantType, Set<String>> idsByType, PlantType type) {
        int required = idsByType.get(type) != null ? idsByType.get(type).size() : 0;
        return Math.max(8, required + 4);
    }

    private void loadInstancedType(Context context, PlantType type, String path, int count) {
        loadInstancedType(context, type, path, count, false);
    }

    private void loadInstancedType(
            Context context,
            PlantType type,
            String path,
            int count,
            boolean separateAnimatedNodes
    ) {
        try {
            GlbModelLoader.InstancedGlbModel model = separateAnimatedNodes
                    ? ctx.modelLoader.loadSharedResourceInstances(context, path, count)
                    : ctx.modelLoader.loadInstanced(context, path, count);
            if (model != null && model.getAsset() != null) {
                instancedModels.add(model);
                for (FilamentInstance inst : model.getInstances()) {
                    if (inst != null) {
                        ctx.modelLoader.enableInstanceShadows(inst);
                        PlantSlot slot = new PlantSlot();
                        slot.type = type;
                        slot.instance = inst;
                        Animator animator = inst.getAnimator();
                        if (animator.getAnimationCount() > 0) {
                            slot.animator = animator;
                            slot.animationDuration = animator.getAnimationDuration(0);
                        }
                        plantPool.add(slot);
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to load instanced GLB: " + path, e);
        }
    }

    private void hideSlot(PlantSlot slot) {
        float[] hidden = new float[16];
        Matrix.setIdentityM(hidden, 0);
        Matrix.translateM(hidden, 0, 0f, -99999f, 0f);
        Matrix.scaleM(hidden, 0, 0f, 0f, 0f);
        if (slot.instance != null) {
            ctx.modelLoader.setInstanceTransform(slot.instance, hidden);
        }
    }

    public static PlantType resolveType(String pointId, int count) {
        return resolveType(pointId, count, false);
    }

    public static PlantType resolveType(String pointId, int count, boolean hasPhotoColor) {
        return resolveType(pointId, count, hasPhotoColor, false);
    }

    public static PlantType resolveType(String pointId, int count, boolean hasPhotoColor, boolean isLandmarkTree) {
        int hash = Math.abs(pointId.hashCode());
        if (hasPhotoColor) return hash % 2 == 0 ? PlantType.DAISY : PlantType.TULIP;
        if (count <= 1) return PlantType.SPROUT;
        if (count == 2) return PlantType.GRASS;
        if (count <= 4) return PlantType.BUSH;
        return PlantType.TREE;
    }

    private void applyFlowerColor(PlantSlot slot, int color) {
        if (slot.appliedFlowerColor != null && slot.appliedFlowerColor == color) return;

        float red = android.graphics.Color.red(color) / 255f;
        float green = android.graphics.Color.green(color) / 255f;
        float blue = android.graphics.Color.blue(color) / 255f;
        for (MaterialInstance material : slot.instance.getMaterialInstances()) {
            String name = material.getName().toLowerCase(java.util.Locale.ROOT);
            if ((name.contains("petal") || name.contains("flower")) &&
                    material.getMaterial().hasParameter("baseColorFactor")) {
                material.setParameter("baseColorFactor", Colors.RgbaType.SRGB, red, green, blue, 1f);
            }
        }
        slot.appliedFlowerColor = color;
    }

    public void updateAnchors(List<PlantAnchor> anchors) {
        synchronized (anchorLock) {
            activeAnchors.clear();
            if (anchors != null) {
                activeAnchors.addAll(anchors);
            }
        }
    }

    public void clearAnchors() {
        synchronized (anchorLock) {
            activeAnchors.clear();
        }
        for (PlantSlot slot : anchorSlots.values()) {
            hideSlot(slot);
        }
        for (PlantSlot slot : plantPool) {
            slot.ownerAnchorId = null;
        }
        anchorSlots.clear();
        invalidTransformFrames.clear();
    }

    public PlantAnchor hitTest(float touchX, float touchY, float hitRadiusPx) {
        synchronized (anchorLock) {
            float r2 = hitRadiusPx * hitRadiusPx;
            for (PlantAnchor anchor : activeAnchors) {
                float dx = touchX - anchor.screenX;
                float dy = touchY - anchor.screenY;
                if (dx * dx + dy * dy <= r2) {
                    return anchor;
                }
            }
        }
        return null;
    }

    public void update(int screenWidth, int screenHeight, float deltaSeconds) {
        if (screenWidth <= 0 || screenHeight <= 0 || plantPool.isEmpty()) return;
        // Plant animation must not depend on the rabbit's walk/idle state.
        // Clamp unusually large frame gaps, then keep one monotonic plant clock.
        plantAnimationTime += Math.max(0f, Math.min(deltaSeconds, 0.1f));
        List<PlantAnchor> anchors;
        synchronized (anchorLock) {
            anchors = new ArrayList<>(activeAnchors);
        }

        Set<String> visibleAnchorIds = new HashSet<>();
        for (PlantAnchor anchor : anchors) {
            visibleAnchorIds.add(anchor.id);
        }

        // Only release ownership when the anchor is no longer part of the current
        // data set. Panning or list-order changes must never transfer this GLB
        // instance to a different coordinate.
        Iterator<Map.Entry<String, PlantSlot>> staleIterator = anchorSlots.entrySet().iterator();
        while (staleIterator.hasNext()) {
            Map.Entry<String, PlantSlot> entry = staleIterator.next();
            String anchorId = entry.getKey();
            boolean isMissing = !visibleAnchorIds.contains(anchorId);
            if (isMissing) {
                hideSlot(entry.getValue());
                if (anchorId.equals(entry.getValue().ownerAnchorId)) {
                    entry.getValue().ownerAnchorId = null;
                }
                staleIterator.remove();
                invalidTransformFrames.remove(anchorId);
            }
        }

        // Keep already-owned instances ahead of unassigned anchors. On-screen
        // ordering affects only first assignment, never an existing ownership.
        anchors.sort((first, second) -> {
            int onScreenOrder = Boolean.compare(second.isOnScreen, first.isOnScreen);
            if (onScreenOrder != 0) return onScreenOrder;
            boolean firstAssigned = anchorSlots.containsKey(first.id);
            boolean secondAssigned = anchorSlots.containsKey(second.id);
            return Boolean.compare(secondAssigned, firstAssigned);
        });

        boolean[] slotUsed = new boolean[plantPool.size()];
        Set<PlantSlot> usedSlots = new HashSet<>();
        Set<String> processedAnchorIds = new HashSet<>();

        for (PlantAnchor anchor : anchors) {
            if (!processedAnchorIds.add(anchor.id)) continue;
            PlantType desiredType = resolveType(
                    anchor.id,
                    anchor.count,
                    anchor.hasPhotoColor,
                    anchor.isLandmarkTree
            );

            // 1. 기존 anchor는 같은 슬롯을 계속 사용한다.
            PlantSlot slot = anchorSlots.get(anchor.id);
            if (slot != null && !anchor.id.equals(slot.ownerAnchorId)) {
                anchorSlots.remove(anchor.id);
                slot = null;
            }
            if (slot != null && (usedSlots.contains(slot) || slot.type != desiredType)) {
                if (slot.type != desiredType) {
                    hideSlot(slot);
                }
                if (anchor.id.equals(slot.ownerAnchorId)) {
                    slot.ownerAnchorId = null;
                }
                anchorSlots.remove(anchor.id);
                slot = null;
            }

            // 새 anchor만 타입이 맞는 미사용 슬롯을 배정한다.
            if (slot == null) {
                for (PlantSlot candidate : plantPool) {
                    if (!usedSlots.contains(candidate)
                            && candidate.ownerAnchorId == null
                            && candidate.type == desiredType) {
                        slot = candidate;
                        break;
                    }
                }
            }
            if (slot == null) {
                // 다른 타입으로 대체하면 일반 수풀이 나무로 보일 수 있으므로 생략한다.
                continue;
            }
            slot.ownerAnchorId = anchor.id;
            anchorSlots.put(anchor.id, slot);
            usedSlots.add(slot);

            if (anchor.hasPhotoColor &&
                    (slot.type == PlantType.DAISY || slot.type == PlantType.TULIP)) {
                applyFlowerColor(slot, anchor.color);
            }

            int slotIdx = plantPool.indexOf(slot);
            if (slotIdx >= 0) {
                slotUsed[slotIdx] = true;
            }

            // MapLibre's projected screen point is authoritative. Converting
            // every registered point each frame removes buffer enter/exit events;
            // Filament's camera frustum handles what is actually drawn.
            if (!Float.isFinite(anchor.screenX) || !Float.isFinite(anchor.screenY)) {
                retainOrHideInvalidTransform(anchor.id, slot);
                continue;
            }
            com.example.chatagent.platform.rendering3d.engine.physics.Vector3 groundPoint =
                    projection != null
                            ? projection.screenToPlane(anchor.screenX, anchor.screenY, 0f)
                            : null;
            if (groundPoint == null) {
                retainOrHideInvalidTransform(anchor.id, slot);
                continue;
            }
            invalidTransformFrames.remove(anchor.id);

            float worldX = groundPoint.x;
            float worldZ = groundPoint.z;

            // 3. 식물 4x4 변환 행렬 구성
            float[] plantMatrix = new float[16];
            Matrix.setIdentityM(plantMatrix, 0);

            Matrix.translateM(plantMatrix, 0, worldX, 0f, worldZ);

            int hash = anchor.id.hashCode() & 0x7fffffff;
            float baseRot = (hash % 360);
            Matrix.rotateM(plantMatrix, 0, baseRot, 0f, 1f, 0f);

            // Keep the root transform exclusively for map placement. Wind is
            // authored inside each GLB, so panning cannot change its phase or
            // rotate an off-center model root across the map.
            if (slot.animator != null && slot.animationDuration > 0.0001f) {
                float phaseUnit = (hash % 10_000) / 10_000f;
                float animationTime = (plantAnimationTime + phaseUnit * slot.animationDuration)
                        % slot.animationDuration;
                slot.animator.applyAnimation(0, animationTime);
            }

            float selectedBaseScale = desiredType == PlantType.SPROUT
                    || desiredType == PlantType.SOIL_SPROUT ? 2.4f
                    : desiredType == PlantType.GRASS ? 1.7f : 1.25f;
            float selectScale = anchor.isSelected
                    ? selectedBaseScale + (float) Math.sin(plantAnimationTime * 6.0f) * 0.06f
                    : 1.0f;
            // Count 3 is the transitional half-size bush stage. Model-authored
            // scale remains untouched for every other growth stage.
            float growthScale = desiredType == PlantType.BUSH && anchor.count == 3 ? 0.5f : 1.0f;
            float typeScale = desiredType == PlantType.DAISY || desiredType == PlantType.TULIP
                    ? FLOWER_MODEL_SCALE
                    : desiredType == PlantType.GRASS ? GRASS_MODEL_SCALE : 1.0f;
            float totalScale = NATURE_MODEL_WORLD_SCALE * typeScale * growthScale
                    * selectScale * anchor.scaleMultiplier;
            Matrix.scaleM(plantMatrix, 0, totalScale, totalScale, totalScale);

            ctx.modelLoader.setInstanceTransform(slot.instance, plantMatrix);
            if (slot.animator != null && slot.animationDuration > 0.0001f) {
                slot.animator.updateBoneMatrices();
            }
        }

        // 남은 미사용 슬롯은 땅속으로 숨김
        for (int i = 0; i < plantPool.size(); i++) {
            if (!slotUsed[i]) {
                hideSlot(plantPool.get(i));
            }
        }
    }

    private void retainOrHideInvalidTransform(String anchorId, PlantSlot slot) {
        int invalidFrames = invalidTransformFrames.getOrDefault(anchorId, 0) + 1;
        invalidTransformFrames.put(anchorId, invalidFrames);
        if (invalidFrames >= HIDE_AFTER_INVALID_FRAMES) {
            hideSlot(slot);
        }
    }

    public void destroy() {
        clearAnchors();
        if (ctx != null) {
            for (GlbModelLoader.InstancedGlbModel model : instancedModels) {
                ctx.modelLoader.destroyInstanced(model);
            }
            instancedModels.clear();
            plantPool.clear();
        }
        projection = null;
        ctx = null;
        plantAnimationTime = 0f;
    }
}
