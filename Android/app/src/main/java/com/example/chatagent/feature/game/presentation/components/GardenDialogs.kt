package com.example.chatagent.feature.game.presentation.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.chatagent.feature.game.domain.GardenEconomy

@Composable
internal fun GardenHelpDialog(onDismiss: () -> Unit, onReset: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("정원 가꾸는 방법") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("들판은 홈과 연결된 자유 배치 공간이에요. ‘게임하기’를 누르면 머지판이 열려요. 두 화면의 왼쪽 아래 창고 아이콘을 누르면 공용 창고가 펼쳐져요. 아이템을 창고 아이콘 위에 놓으면 첫 빈 칸에 바로 보관돼요. 창고를 열어 원하는 빈 칸에 넣거나, 슬롯에서 다시 드래그해 꺼내 놓을 수도 있어요. 씨앗도 보관할 수 있고 발아 시간은 계속 흘러요.")
                Text("표지판은 토끼 오른쪽의 고정 오브젝트예요. 상점에서 제작하거나 이동·보관할 수 없으며, 표지판 자리에는 다른 아이템을 놓을 수 없어요. 홈에서는 위쪽 화살표로 산책을 시작하고 아래쪽 화살표로 게임을 열 수 있어요.")
                Text("들판의 식물은 꾹 누른 뒤 드래그하거나, 메뉴의 ‘옮기기’·‘창고로 보내기’를 사용하세요. 들판에서는 격자 없이 원하는 위치에 놓을 수 있어요. 가구는 크기와 회전에 맞춘 작은 사각형, 식물은 줄인 원형 영역으로 겹침을 확인해요. 나뭇잎이나 꽃잎은 조금 겹쳐도 가까이 배치할 수 있어요. 영역이 초록색이면 배치 가능, 빨간색이면 다른 식물·토끼와 겹치거나 들판 밖이에요. 실패하거나 드래그를 취소하면 원래 자리에 남아요. 창고·이동·배치는 무료예요. 드래그 대신 식물을 선택하고 목적지를 눌러도 돼요.")

                Text("사과·건초 바구니, 채소 접시, 다육이 화분, 정원 랜턴, 물뿌리개를 그루터기 테이블 위로 드래그해 올릴 수 있어요. 상판에 맞지 않으면 소품을 줄이거나 테이블을 키워주세요. 테이블을 옮기거나 회전하면 위의 소품도 함께 움직여요. 테이블을 창고로 보내면 소품도 각각 빈 칸에 보관돼요.")
                Text("들판을 한 손가락으로 드래그하면 화면이 이동해요. 두 손가락을 벌리면 확대하고, 오므리면 축소해요. 축소하면 처음 화면 밖에 있던 넓은 들판에도 배치할 수 있어요. 두 손가락을 함께 움직이면 카메라가 좌우로 회전하고 위아래로 기울어지며, 비틀어도 회전할 수 있어요. 오른쪽 위 카메라 아이콘은 ‘홈 시점’과 ‘기본 시점’을 전환하고 이동 위치와 배율을 초기화해요. 카메라 조작은 오브젝트 배치를 바꾸지 않아요.")
                Text("새싹1끼리, 새싹2끼리는 종류·색상에 상관없이 합쳐져요. 결과의 종류와 색상은 놓은 칸의 식물을 따라요. 풀·꽃 단계부터는 같은 종류·같은 단계끼리, 꽃은 색상까지 같아야 합쳐져요. 식물을 터치로 선택한 뒤 합칠 식물을 눌러도 돼요. 빈칸으로 이동하거나 합성할 수 없는 식물끼리 자리를 바꾸려면 드래그하세요. 자리 교환은 무료예요. 합성할 식물의 1~5단계에 따라 에너지를 1 / 2 / 4 / 8 / 16씩 쓰며, 이동과 배치는 무료예요.")
                Text("머지판의 빈칸을 터치하면 ${GardenEconomy.SPROUT_COST}금화로 씨앗을 심고, 10초 뒤 새싹이 돼요. 앱을 닫아도 시간이 흘러요. 씨앗 심기는 에너지를 쓰지 않으며, 씨앗끼리는 머지할 수 없어요.")
                Text("나무 계열 80% · 꽃 계열 20%(데이지·튤립 각 10%). 꽃 색상은 테마 5색에서 각각 같은 확률로 뽑아요. 새싹은 모두 연한 녹색이고, 자라서 꽃이 되면 종류와 색상을 볼 수 있어요.")
                Text("들판의 집·가구·소품을 꾹 누르면 크기를 50~150% 범위에서 10%씩 조절할 수 있어요. 식물은 크기를 조절할 수 없고, 모든 오브젝트는 시계방향으로 90°씩 회전할 수 있어요. 확대했을 때 겹치면 먼저 빈 곳으로 옮겨주세요. 크기와 방향은 홈 화면에도 반영되고 창고·머지판을 오가도 유지돼요. 머지 결과는 도착 칸 오브젝트의 크기와 방향을 따라요.")
                Text("나무: 씨앗 → 새싹1 → 새싹2 → 풀 → 큰 풀 → 나무 → 제일 큰 나무")
                Text("꽃: 씨앗 → 새싹1 → 새싹2 → 작은 꽃 → 큰 꽃 → 제일 큰 꽃")
                Text("꽃밭 화면에서는 창고의 데이지·튤립을 단계와 관계없이 심을 수 있어요. 1단계는 10분, 2단계는 20분, 3·4단계는 30분 뒤 자라고 앱을 닫아도 성장해요. 최종 단계의 같은 종류 꽃을 상하좌우로 붙이면 1시간마다 주변 인접 빈칸에 혼합색 3단계 꽃이 생겨요. 부모 꽃은 남고, 빈칸이 없으면 번식을 쉬어요. 상단 공용 창고에서 빈 화분으로 드래그해 심고, 꽃이 있는 화분에 놓으면 두 꽃이 서로 자리를 바꿔요. 꽃밭의 꽃은 꾹 누른 뒤 드래그해 옮기거나 자리를 바꿔요. 짧은 터치는 선택만 해요. 창고로 드래그하거나 ‘창고로 보내기’로 머지·들판에 가져갈 수 있어요.")
                Text("산책 보상: ${GardenEconomy.DISTANCE_UNIT_METERS.toInt()}m당 에너지 ${GardenEconomy.WALK_ENERGY_PER_DISTANCE_UNIT}, 빠른 이동 구간을 제외한 1분당 금화 ${GardenEconomy.WALK_GOLD_PER_MINUTE}. 소수점 이하는 버리고 기록마다 한 번 지급해요. 보유 금화는 최초 적용 때 기존 산책 기록으로 다시 계산하고, 이후 새 기록이 추가될 때 보상을 받아요.")
                Text("수확하면 식물은 사라지고 해당 재화를 받아요. 종류와 색상에 관계없이 새싹1 / 새싹2는 금화 ${GardenEconomy.SPROUT_HARVEST_GOLD.joinToString(" / ")}개예요. 씨앗은 새싹이 된 뒤 수확할 수 있어요.")
                Text("풀 / 큰 풀 / 나무 / 제일 큰 나무는 나무 ${GardenEconomy.GRASS_HARVEST_WOOD.joinToString(" / ")}개, 작은 꽃 / 큰 꽃 / 제일 큰 꽃은 꽃 ${GardenEconomy.FLOWER_HARVEST_FLOWERS.joinToString(" / ")}개를 받아요. 나무·꽃 재화로 아이템을 만드는 기능은 추후 추가됩니다.")

            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("닫기") } },
        dismissButton = {
            TextButton(onClick = onReset) { Text("정원 초기화") }
        }
    )
}

@Composable
internal fun GardenResetDialog(onDismiss: () -> Unit, onReset: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("정원을 초기화할까요?") },
        text = { Text("들판·머지판·꽃밭·창고의 식물, 나무·꽃 재화와 수확 기록을 초기화합니다. 금화는 지금까지 저장된 산책 기록의 시간으로 다시 계산합니다(1분당 ${GardenEconomy.WALK_GOLD_PER_MINUTE}금화, 빠른 이동 구간 제외). 에너지도 저장된 산책 거리로 다시 계산합니다(${GardenEconomy.DISTANCE_UNIT_METERS.toInt()}m당 ${GardenEconomy.WALK_ENERGY_PER_DISTANCE_UNIT}에너지). 산책 보상 지급 이력은 유지되어 같은 기록으로 중복 지급되지 않습니다.") },
        confirmButton = {
            TextButton(onClick = onReset) { Text("초기화") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } }
    )
}
