package com.example.chatagent.platform.weather

data class KmaStation(
    val id: Int,
    val name: String,
    val latitude: Double,
    val longitude: Double
)

/**
 * 대한민국 기상청 종관기상관측(ASOS) 지상관측소 97개 목록 및 가장 가까운 관측소 매핑 레지스트리
 */
object KmaStationRegistry {

    val STATIONS: List<KmaStation> = listOf(
        KmaStation(90, "속초", 38.2509, 128.5647),
        KmaStation(93, "북춘천", 37.9475, 127.7547),
        KmaStation(95, "철원", 38.1479, 127.3042),
        KmaStation(98, "동두천", 37.9019, 127.0607),
        KmaStation(99, "파주", 37.8859, 126.7665),
        KmaStation(100, "대관령", 37.6771, 128.7183),
        KmaStation(101, "춘천", 37.9026, 127.7357),
        KmaStation(102, "백령", 37.9661, 124.6305),
        KmaStation(104, "북강릉", 37.8046, 128.8554),
        KmaStation(105, "강릉", 37.7515, 128.891),
        KmaStation(106, "동해", 37.5071, 129.1243),
        KmaStation(108, "서울", 37.5714, 126.9658),
        KmaStation(112, "인천", 37.4777, 126.6249),
        KmaStation(114, "원주", 37.3375, 127.9466),
        KmaStation(115, "울릉도", 37.4813, 130.8986),
        KmaStation(119, "수원", 37.2723, 126.9853),
        KmaStation(121, "영월", 37.1813, 128.4574),
        KmaStation(127, "충주", 36.9705, 127.9525),
        KmaStation(129, "서산(농)", 36.7737, 126.4959),
        KmaStation(130, "울진", 36.9918, 129.4128),
        KmaStation(131, "청주", 36.6392, 127.4407),
        KmaStation(133, "대전", 36.372, 127.3721),
        KmaStation(135, "추풍령", 36.2202, 127.9946),
        KmaStation(136, "안동", 36.5729, 128.7073),
        KmaStation(137, "상주", 36.4084, 128.1574),
        KmaStation(138, "포항", 36.032, 129.38),
        KmaStation(140, "군산", 36.0053, 126.7614),
        KmaStation(143, "대구", 35.8852, 128.619),
        KmaStation(146, "전주", 35.8215, 127.155),
        KmaStation(152, "울산", 35.5601, 129.3203),
        KmaStation(155, "창원", 35.1702, 128.5728),
        KmaStation(156, "광주", 35.1729, 126.8916),
        KmaStation(159, "부산", 35.1047, 129.032),
        KmaStation(162, "통영", 34.8454, 128.4356),
        KmaStation(165, "목포", 34.8173, 126.3815),
        KmaStation(168, "여수", 34.7393, 127.7406),
        KmaStation(169, "흑산도", 34.6872, 125.451),
        KmaStation(170, "완도", 34.3959, 126.7018),
        KmaStation(172, "고창", 35.3482, 126.599),
        KmaStation(174, "순천", 35.0204, 127.3694),
        KmaStation(177, "홍성(예)", 36.6575, 126.6877),
        KmaStation(181, "서청주", 36.6399, 127.3846),
        KmaStation(184, "제주", 33.5141, 126.5297),
        KmaStation(185, "고산(감)", 33.2938, 126.1628),
        KmaStation(188, "성산", 33.3868, 126.8802),
        KmaStation(189, "서귀포", 33.2462, 126.5653),
        KmaStation(192, "진주", 35.1638, 128.04),
        KmaStation(201, "강화", 37.7074, 126.4463),
        KmaStation(202, "양평", 37.4886, 127.4945),
        KmaStation(203, "이천", 37.264, 127.4842),
        KmaStation(211, "인제", 38.0599, 128.1681),
        KmaStation(212, "홍천", 37.6836, 127.8804),
        KmaStation(216, "태백", 37.1704, 128.9893),
        KmaStation(217, "정선군", 37.3807, 128.6731),
        KmaStation(221, "제천", 37.1593, 128.1943),
        KmaStation(226, "보은", 36.4876, 127.7342),
        KmaStation(232, "천안", 36.7796, 127.1191),
        KmaStation(235, "보령", 36.3272, 126.5574),
        KmaStation(236, "부여", 36.2724, 126.9208),
        KmaStation(238, "금산", 36.1056, 127.4818),
        KmaStation(239, "세종", 36.4852, 127.2444),
        KmaStation(243, "부안", 35.7296, 126.7166),
        KmaStation(244, "임실", 35.612, 127.2856),
        KmaStation(245, "정읍", 35.5633, 126.839),
        KmaStation(247, "남원", 35.4213, 127.3965),
        KmaStation(248, "장수", 35.657, 127.5203),
        KmaStation(251, "고창군", 35.4235, 126.6923),
        KmaStation(252, "영광군", 35.2837, 126.4778),
        KmaStation(253, "김해시", 35.2298, 128.8908),
        KmaStation(254, "순창군", 35.3713, 127.1286),
        KmaStation(255, "북창원", 35.2266, 128.6726),
        KmaStation(257, "양산시", 35.3074, 129.0201),
        KmaStation(258, "보성군", 34.7633, 127.2123),
        KmaStation(259, "강진군", 34.6446, 126.7841),
        KmaStation(260, "장흥", 34.6889, 126.9195),
        KmaStation(261, "해남", 34.5538, 126.5691),
        KmaStation(262, "고흥", 34.6183, 127.2757),
        KmaStation(263, "의령군", 35.3226, 128.2881),
        KmaStation(264, "함양군", 35.5114, 127.7454),
        KmaStation(266, "광양시", 34.9434, 127.6914),
        KmaStation(268, "진도군", 34.473, 126.2585),
        KmaStation(271, "봉화", 36.9436, 128.9145),
        KmaStation(272, "영주", 36.8718, 128.5169),
        KmaStation(273, "문경", 36.6273, 128.1488),
        KmaStation(276, "청송군", 36.4351, 129.0401),
        KmaStation(277, "영덕", 36.5304, 129.4117),
        KmaStation(278, "의성", 36.3561, 128.6886),
        KmaStation(279, "구미", 36.1306, 128.3206),
        KmaStation(281, "영천", 35.9774, 128.9514),
        KmaStation(283, "경주시", 35.8175, 129.2012),
        KmaStation(284, "거창", 35.6674, 127.9099),
        KmaStation(285, "합천", 35.5651, 128.1699),
        KmaStation(288, "밀양", 35.4915, 128.7441),
        KmaStation(289, "산청", 35.413, 127.8791),
        KmaStation(294, "거제", 34.8882, 128.6046),
        KmaStation(295, "남해", 34.8166, 127.9264),
        KmaStation(296, "북부산", 35.2178, 128.9602)
    )

    /**
     * 주어진 위도/경도와 유클리드 근사 거리 기준 가장 가까운 관측소를 반환합니다.
     */
    fun findNearestStation(latitude: Double, longitude: Double): KmaStation {
        var closest = STATIONS[0]
        var minDistanceSq = Double.MAX_VALUE
        for (station in STATIONS) {
            val dLat = (station.latitude - latitude) * 111.0
            val dLng = (station.longitude - longitude) * 88.0
            val distSq = dLat * dLat + dLng * dLng
            if (distSq < minDistanceSq) {
                minDistanceSq = distSq
                closest = station
            }
        }
        return closest
    }
}
