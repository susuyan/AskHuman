package com.naituw.humaninloop.protocol

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonElement

/**
 * Registry of all catalog wire message types (plus helper access to `traffic.usage`),
 * enabling strict cross-language fixture verification and dynamic dispatch.
 * Mirrors `MessageRegistry` in `AHProtocol/Messages.swift`.
 */
object MessageRegistry {
    @Suppress("UNCHECKED_CAST")
    private val serializers: Map<String, KSerializer<WireMessage>> = linkedMapOf(
        PairRequest.TYPE to PairRequest.serializer(),
        PairPending.TYPE to PairPending.serializer(),
        PairReject.TYPE to PairReject.serializer(),
        PairAccept.TYPE to PairAccept.serializer(),
        PairDone.TYPE to PairDone.serializer(),
        Hello.TYPE to Hello.serializer(),
        HelloAck.TYPE to HelloAck.serializer(),
        ErrorBody.TYPE to ErrorBody.serializer(),
        Resync.TYPE to Resync.serializer(),
        Ping.TYPE to Ping.serializer(),
        Pong.TYPE to Pong.serializer(),
        MacInfo.TYPE to MacInfo.serializer(),
        Unpair.TYPE to Unpair.serializer(),
        Unpaired.TYPE to Unpaired.serializer(),
        PushRegister.TYPE to PushRegister.serializer(),
        PushState.TYPE to PushState.serializer(),
        PushDeliver.TYPE to PushDeliver.serializer(),
        PushAck.TYPE to PushAck.serializer(),
        PushUnregister.TYPE to PushUnregister.serializer(),
        PushProbe.TYPE to PushProbe.serializer(),
        PushProbeAck.TYPE to PushProbeAck.serializer(),
        InboxSnapshot.TYPE to InboxSnapshot.serializer(),
        RequestNew.TYPE to RequestNew.serializer(),
        RequestGet.TYPE to RequestGet.serializer(),
        RequestFull.TYPE to RequestFull.serializer(),
        RequestAck.TYPE to RequestAck.serializer(),
        RequestSeen.TYPE to RequestSeen.serializer(),
        RequestResolved.TYPE to RequestResolved.serializer(),
        AnswerSubmit.TYPE to AnswerSubmit.serializer(),
        AnswerAck.TYPE to AnswerAck.serializer(),
        NoteAckBatch.TYPE to NoteAckBatch.serializer(),
        NoteAckBatchAck.TYPE to NoteAckBatchAck.serializer(),
        ConfirmDecide.TYPE to ConfirmDecide.serializer(),
        ConfirmAck.TYPE to ConfirmAck.serializer(),
        AgentsSnapshot.TYPE to AgentsSnapshot.serializer(),
        AgentsDelta.TYPE to AgentsDelta.serializer(),
        FollowSet.TYPE to FollowSet.serializer(),
        FollowState.TYPE to FollowState.serializer(),
        FollowEvent.TYPE to FollowEvent.serializer(),
        WatchOpen.TYPE to WatchOpen.serializer(),
        WatchClose.TYPE to WatchClose.serializer(),
        WatchFrame.TYPE to WatchFrame.serializer(),
        WatchClosed.TYPE to WatchClosed.serializer(),
        InterjectSend.TYPE to InterjectSend.serializer(),
        InterjectAck.TYPE to InterjectAck.serializer(),
        InterjectClear.TYPE to InterjectClear.serializer(),
        InterjectQuery.TYPE to InterjectQuery.serializer(),
        InterjectState.TYPE to InterjectState.serializer(),
        InterjectConsumed.TYPE to InterjectConsumed.serializer(),
        TaskOptionsGet.TYPE to TaskOptionsGet.serializer(),
        TaskOptions.TYPE to TaskOptions.serializer(),
        TaskWorkspaceEdit.TYPE to TaskWorkspaceEdit.serializer(),
        TaskWorkspaceEditResult.TYPE to TaskWorkspaceEditResult.serializer(),
        TaskWorkspaceBrowse.TYPE to TaskWorkspaceBrowse.serializer(),
        TaskWorkspaceBrowseResult.TYPE to TaskWorkspaceBrowseResult.serializer(),
        TaskWorkspaceAdd.TYPE to TaskWorkspaceAdd.serializer(),
        TaskWorkspaceAddResult.TYPE to TaskWorkspaceAddResult.serializer(),
        TaskTodosGet.TYPE to TaskTodosGet.serializer(),
        TaskTodos.TYPE to TaskTodos.serializer(),
        TaskSkillsGet.TYPE to TaskSkillsGet.serializer(),
        TaskSkills.TYPE to TaskSkills.serializer(),
        TaskCreate.TYPE to TaskCreate.serializer(),
        TaskStatus.TYPE to TaskStatus.serializer(),
        SlotTake.TYPE to SlotTake.serializer(),
        SlotState.TYPE to SlotState.serializer(),
        AwayState.TYPE to AwayState.serializer(),
        AwaySet.TYPE to AwaySet.serializer(),
        AwaySessionSet.TYPE to AwaySessionSet.serializer(),
        AwayAgentSet.TYPE to AwayAgentSet.serializer(),
        AwayMuteAck.TYPE to AwayMuteAck.serializer(),
        MarksState.TYPE to MarksState.serializer(),
        SessionEdit.TYPE to SessionEdit.serializer(),
        SessionEditResult.TYPE to SessionEditResult.serializer(),
        TodoProjectsGet.TYPE to TodoProjectsGet.serializer(),
        TodoProjects.TYPE to TodoProjects.serializer(),
        TodoListGet.TYPE to TodoListGet.serializer(),
        ProjectTodos.TYPE to ProjectTodos.serializer(),
        TodoOperation.TYPE to TodoOperation.serializer(),
        TodoAck.TYPE to TodoAck.serializer(),
        TodoGet.TYPE to TodoGet.serializer(),
        TodoDetail.TYPE to TodoDetail.serializer(),
        TodoWatch.TYPE to TodoWatch.serializer(),
        TodoChanged.TYPE to TodoChanged.serializer(),
        SessionHistoryGet.TYPE to SessionHistoryGet.serializer(),
        SessionHistory.TYPE to SessionHistory.serializer(),
        HistoryExchangeGet.TYPE to HistoryExchangeGet.serializer(),
        HistoryExchange.TYPE to HistoryExchange.serializer(),
        AssetLinkGet.TYPE to AssetLinkGet.serializer(),
        AssetLink.TYPE to AssetLink.serializer(),
        HtmlGet.TYPE to HtmlGet.serializer(),
        HtmlChunk.TYPE to HtmlChunk.serializer(),
        AssetGet.TYPE to AssetGet.serializer(),
        AssetChunk.TYPE to AssetChunk.serializer(),
        AssetError.TYPE to AssetError.serializer(),
        UploadBegin.TYPE to UploadBegin.serializer(),
        UploadChunk.TYPE to UploadChunk.serializer(),
        UploadAck.TYPE to UploadAck.serializer(),
        UploadCancel.TYPE to UploadCancel.serializer(),
        DirectRequest.TYPE to DirectRequest.serializer(),
        DirectOffer.TYPE to DirectOffer.serializer(),
        PreviewStart.TYPE to PreviewStart.serializer(),
        PreviewReady.TYPE to PreviewReady.serializer(),
        PreviewData.TYPE to PreviewData.serializer(),
        PreviewEnd.TYPE to PreviewEnd.serializer(),
    ) as Map<String, KSerializer<WireMessage>>

    /**
     * All registered catalog message types (excluding out-of-registry `traffic.usage`).
     */
    val allTypes: Set<String> get() = serializers.keys

    /**
     * All wire message types including `traffic.usage`.
     */
    val allTypesIncludingTraffic: Set<String> get() = serializers.keys + TrafficSync.TYPE

    @Suppress("UNCHECKED_CAST")
    fun serializerFor(type: String, includeTraffic: Boolean = false): KSerializer<WireMessage>? {
        serializers[type]?.let { return it }
        if (includeTraffic && type == TrafficSync.TYPE) {
            return TrafficSync.serializer() as KSerializer<WireMessage>
        }
        return null
    }

    /**
     * Strictly decodes [body] as the registered catalog type [type] and encodes it back to a [JsonElement].
     * Returns `null` for an unregistered type.
     */
    fun normalize(type: String, body: JsonElement): Result<JsonElement>? {
        val serializer = serializers[type] ?: return null
        return runCatching {
            val decoded = AhJson.decodeFromJsonElement(serializer, body)
            AhJson.encodeToJsonElement(serializer, decoded)
        }
    }

    /**
     * Decodes a [Plain] message into a typed [WireMessage] (including `traffic.usage`), or `null` if unknown.
     */
    fun decode(plain: Plain): WireMessage? {
        val serializer = serializerFor(plain.t, includeTraffic = true) ?: return null
        return AhJson.decodeFromJsonElement(serializer, plain.b)
    }
}
