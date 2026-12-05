package com.example.chatagent.feature.game.domain

import com.example.chatagent.feature.game.domain.GardenShopCategory.*

object GardenShopCatalog {
    fun find(id: String): GardenShopItem? = items.firstOrNull { it.id == id }

    // Authored Blender dimensions, converted uniformly to garden world units.
    // These dimensions drive placement only; models are never fitted to a height or radius.
    val items: List<GardenShopItem> = listOf(
        GardenShopItem("AcornHouse", "도토리 집", SHELTER, height = 202.793670f, radius = 125.374036f, widthPerHeight = 0.789177f, depthPerHeight = 0.951870f, woodCost = 850, flowerCost = 200),
        GardenShopItem("Cottage", "작은 오두막", SHELTER, height = 241.240723f, radius = 148.909901f, widthPerHeight = 0.901075f, depthPerHeight = 0.843882f, woodCost = 1000, flowerCost = 100),
        GardenShopItem("MossStumpHouse", "이끼 그루터기 집", SHELTER, height = 173.882892f, radius = 124.999761f, widthPerHeight = 0.951991f, depthPerHeight = 1.077417f, woodCost = 750, flowerCost = 150),
        GardenShopItem("MushroomHouse", "버섯 집", SHELTER, height = 192.880413f, radius = 137.563979f, widthPerHeight = 0.996709f, depthPerHeight = 1.020410f, woodCost = 700, flowerCost = 500),
        GardenShopItem("LeafCanopyHideout", "나뭇잎 쉼터", SHELTER, height = 95.053541f, radius = 77.727829f, widthPerHeight = 1.156433f, depthPerHeight = 1.156448f, woodCost = 350, flowerCost = 100),
        GardenShopItem("HollowLogTunnel", "통나무 터널", SHELTER, height = 102.041002f, radius = 76.751543f, widthPerHeight = 0.875957f, depthPerHeight = 1.222988f, woodCost = 300, flowerCost = 0),
        GardenShopItem("AcornStorageChest", "도토리 수납장", FURNITURE, height = 43.915497f, radius = 39.850892f, widthPerHeight = 1.547666f, depthPerHeight = 0.947921f, woodCost = 220, flowerCost = 20),
        GardenShopItem("MushroomTeaTable", "버섯 티 테이블", FURNITURE, height = 27.941557f, radius = 38.535456f, widthPerHeight = 2.114285f, depthPerHeight = 1.771429f, woodCost = 180, flowerCost = 100),
        GardenShopItem("CarrotCushion", "당근 쿠션", FURNITURE, height = 25.485880f, radius = 47.908464f, widthPerHeight = 1.463140f, depthPerHeight = 3.463218f, woodCost = 60, flowerCost = 80),
        GardenShopItem("LeafNestBed", "나뭇잎 침대", FURNITURE, height = 46.941601f, radius = 74.806337f, widthPerHeight = 1.868121f, depthPerHeight = 2.582329f, woodCost = 280, flowerCost = 120),
        GardenShopItem("LogBench", "통나무 벤치", FURNITURE, height = 64.548547f, radius = 54.775477f, widthPerHeight = 1.511776f, depthPerHeight = 0.771348f, woodCost = 200, flowerCost = 0),
        GardenShopItem("LowWoodenPlatform", "작은 나무 데크", FURNITURE, height = 33.887010f, radius = 69.014794f, widthPerHeight = 2.440000f, depthPerHeight = 3.261534f, woodCost = 400, flowerCost = 0),
        GardenShopItem("MushroomStools", "버섯 의자", FURNITURE, height = 27.941554f, radius = 32.267149f, widthPerHeight = 1.969047f, depthPerHeight = 1.207139f, woodCost = 100, flowerCost = 60),
        GardenShopItem("StumpTable", "그루터기 테이블", FURNITURE, height = 36.159660f, radius = 46.114261f, widthPerHeight = 1.803540f, depthPerHeight = 1.803541f, woodCost = 180, flowerCost = 0),
        GardenShopItem("TwigShelf", "나뭇가지 선반", FURNITURE, height = 78.791077f, radius = 36.655424f, widthPerHeight = 0.824919f, depthPerHeight = 0.430393f, woodCost = 160, flowerCost = 0),
        GardenShopItem("CloverPatch", "클로버 밭", PLANT, height = 15.408949f, radius = 25.768817f, widthPerHeight = 2.534493f, depthPerHeight = 2.182446f, woodCost = 10, flowerCost = 30),
        GardenShopItem("Fern", "고사리", PLANT, height = 46.226845f, radius = 31.816403f, widthPerHeight = 0.967296f, depthPerHeight = 0.979379f, woodCost = 20, flowerCost = 40),
        GardenShopItem("Lavender", "라벤더", PLANT, height = 55.069670f, radius = 20.814231f, widthPerHeight = 0.529180f, depthPerHeight = 0.539805f, woodCost = 20, flowerCost = 120),
        GardenShopItem("MushroomCluster", "버섯 모둠", PLANT, height = 27.736105f, radius = 23.273911f, widthPerHeight = 1.323891f, depthPerHeight = 1.031406f, woodCost = 30, flowerCost = 60),
        GardenShopItem("SucculentPot", "다육이 화분", PLANT, height = 27.736105f, radius = 15.382318f, widthPerHeight = 0.787469f, depthPerHeight = 0.781151f, woodCost = 40, flowerCost = 50),
        GardenShopItem("Sunflower", "해바라기", PLANT, height = 118.135259f, radius = 34.562950f, widthPerHeight = 0.543176f, depthPerHeight = 0.217603f, woodCost = 30, flowerCost = 150),
        GardenShopItem("WoodlandStreetLamp", "숲 가로등", DECORATION, height = 165.389348f, radius = 56.317700f, widthPerHeight = 0.629896f, depthPerHeight = 0.258913f, woodCost = 350, flowerCost = 180),
        GardenShopItem("WoodlandCampfire", "숲 모닥불", DECORATION, height = 52.595879f, radius = 37.024415f, widthPerHeight = 0.992811f, depthPerHeight = 0.998228f, woodCost = 120, flowerCost = 0),
        GardenShopItem("AppleBasket", "사과 바구니", DECORATION, height = 32.872419f, radius = 21.686971f, widthPerHeight = 0.933003f, depthPerHeight = 0.933000f, woodCost = 50, flowerCost = 30),
        GardenShopItem("Birdhouse", "새집", DECORATION, height = 132.208763f, radius = 47.613409f, widthPerHeight = 0.485223f, depthPerHeight = 0.532312f, woodCost = 200, flowerCost = 50),
        GardenShopItem("FallenLog", "쓰러진 통나무", DECORATION, height = 53.784547f, radius = 52.431588f, widthPerHeight = 1.803347f, depthPerHeight = 0.741101f, woodCost = 80, flowerCost = 0),
        GardenShopItem("FlowerLamp", "꽃 조명", DECORATION, height = 90.234797f, radius = 38.552724f, widthPerHeight = 0.761783f, depthPerHeight = 0.387110f, woodCost = 120, flowerCost = 250),
        GardenShopItem("GardenLantern", "정원 랜턴", DECORATION, height = 30.817895f, radius = 12.754883f, widthPerHeight = 0.585313f, depthPerHeight = 0.585314f, woodCost = 80, flowerCost = 100),
        GardenShopItem("HayBasket", "건초 바구니", DECORATION, height = 33.653137f, radius = 38.438783f, widthPerHeight = 1.818192f, depthPerHeight = 1.383007f, woodCost = 40, flowerCost = 0),
        GardenShopItem("MossyRocks", "이끼 바위", DECORATION, height = 23.627051f, radius = 31.701954f, widthPerHeight = 2.266038f, depthPerHeight = 1.437500f, woodCost = 30, flowerCost = 10),
        GardenShopItem("SteppingStones", "디딤돌", DECORATION, height = 12.402646f, radius = 57.023708f, widthPerHeight = 6.666666f, depthPerHeight = 6.333334f, woodCost = 60, flowerCost = 0),
        GardenShopItem("VegetableDish", "채소 접시", DECORATION, height = 18.753647f, radius = 35.957013f, widthPerHeight = 2.711518f, depthPerHeight = 2.711523f, woodCost = 30, flowerCost = 20),
        GardenShopItem("WateringCan", "물뿌리개", DECORATION, height = 26.708840f, radius = 29.950404f, widthPerHeight = 2.060005f, depthPerHeight = 0.886698f, woodCost = 70, flowerCost = 20)
    )
}
