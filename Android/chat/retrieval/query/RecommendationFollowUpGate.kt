package com.example.chatagent.feature.chat.retrieval.query

/** Reject recommendation-only interpretations that have no anchor in the user's new utterance. */
object RecommendationFollowUpGate {
    private val explicitRequest = Regex("추천(?:해주세요|해줘|해줄래|해봐|해볼까|받|좀|할까|해(?=$|[\\s.!?~]))|골라\\s*(?:줘|줄래|봐)|바꿔\\s*(?:줘|줄래)|다시\\s*보여|다른\\s*(?:경로|코스|길|노래|곡|옷).*(?:보여|추천|골라)|어디로\\s*갈|뭘\\s*입|뭐\\s*들")
    private val namedReaction = Regex("(?:추천|경로|코스|산책길|노래|곡|옷차림|겉옷).*(?:좋|싫|별로|멀|길어|길다|짧|괜찮|부담)|(?:좋|싫|별로|멀|길어|길다|짧|괜찮|부담).*(?:추천|경로|코스|산책길|노래|곡|옷차림|겉옷)")
    private val shortReaction = Regex("^(?:마음에들어|맘에들어|별로야|별로네|좋아|좋네|싫어|괜찮아|괜찮네|고마워|너무멀어|좀멀어|너무길어|너무짧아|딱내마음을읽었네)$")

    fun isRecommendationFollowUp(text: String): Boolean {
        val normalized = text.trim().lowercase()
        if (explicitRequest.containsMatchIn(normalized) || namedReaction.containsMatchIn(normalized)) return true
        val compact = normalized.replace(Regex("[\\s.,!?;~…ㅋㅎ]+"), "")
        return shortReaction.matches(compact)
    }
}
