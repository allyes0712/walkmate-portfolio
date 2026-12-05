package com.example.chatagent.platform.map.theme

import com.example.chatagent.platform.map.theme.MapStyles

/**
 * 건물과 도로는 깔끔한 무채색(모던 그레이/화이트)으로 정돈하고,
 * 녹지는 산뜻한 초록색, 물은 시원한 푸른색으로 생기를 부여한 미니멀 맵 스타일
 */
object MapStyles {
    val MINIMAL_JSON = """
        [
          {
            "elementType": "labels",
            "stylers": [{ "visibility": "off" }]
          },
          {
            "featureType": "administrative",
            "elementType": "geometry",
            "stylers": [{ "visibility": "off" }]
          },
          {
            "featureType": "poi",
            "elementType": "labels",
            "stylers": [{ "visibility": "off" }]
          },
          {
            "featureType": "poi",
            "elementType": "geometry",
            "stylers": [{ "color": "#FAF8F5" }]
          },
          {
            "featureType": "poi.park",
            "elementType": "geometry",
            "stylers": [{ "color": "#dfede0" }]
          },
          {
            "featureType": "road",
            "elementType": "geometry",
            "stylers": [{ "color": "#ffffff" }]
          },
          {
            "featureType": "road",
            "elementType": "geometry.stroke",
            "stylers": [{ "color": "#e8e4dc" }, { "weight": 0.8 }]
          },
          {
            "featureType": "road.highway",
            "elementType": "geometry",
            "stylers": [{ "color": "#ffffff" }]
          },
          {
            "featureType": "road.highway",
            "elementType": "geometry.stroke",
            "stylers": [{ "color": "#ded9ce" }, { "weight": 1.0 }]
          },
          {
            "featureType": "road",
            "elementType": "labels",
            "stylers": [{ "visibility": "off" }]
          },
          {
            "featureType": "transit",
            "stylers": [{ "visibility": "off" }]
          },
          {
            "featureType": "water",
            "elementType": "geometry",
            "stylers": [{ "color": "#d8e8f8" }]
          },
          {
            "featureType": "landscape",
            "elementType": "geometry",
            "stylers": [{ "color": "#FAF8F5" }]
          },
          {
            "featureType": "landscape.man_made",
            "elementType": "geometry",
            "stylers": [{ "color": "#FAF8F5" }]
          },
          {
            "featureType": "landscape.natural",
            "elementType": "geometry",
            "stylers": [{ "color": "#dfede0" }]
          }
        ]
    """.trimIndent()

    /**
     * 배경 지도의 모든 기본 요소(도로, 건물, 라벨, 수계 등)를 숨기고,
     * 오직 부드러운 페이퍼/크림 캔버스 톤만 남겨 사용자가 걸은 경로만 길로 표현하는 스타일
     */
    val ROUTE_ONLY_PAPER_JSON = """
        [
          {
            "featureType": "all",
            "stylers": [{ "visibility": "off" }]
          },
          {
            "featureType": "landscape",
            "elementType": "geometry",
            "stylers": [
              { "visibility": "on" },
              { "color": "#FAF8F5" }
            ]
          },
          {
            "featureType": "water",
            "elementType": "geometry",
            "stylers": [
              { "visibility": "on" },
              { "color": "#FAF8F5" }
            ]
          }
        ]
    """.trimIndent()
}
