package com.example.chatagent.feature.game.domain

/** 한 산책의 산출액. 실제 지급액은 정산 시 기존 지급 이력과 잔액 한도를 반영한다. */
data class WalkReward(val recordId: String, val coins: Long, val energy: Long = 0)
