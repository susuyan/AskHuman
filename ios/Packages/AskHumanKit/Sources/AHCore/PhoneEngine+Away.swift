import Foundation
import AHProtocol

// Away mode commands (docs/specs/special-replies.md D31–D34, N9). Each Mac keeps its own state, so
// the phone talks to the Macs one by one; the answer is the Mac's `away.state` push, which lands in
// `MacState.away` like any change made on the Mac itself.

extension PhoneEngine {
    public func setAway(macId: String, on: Bool, note: String?) async throws {
        try requireAwayMac(macId)
        let message = AwaySet(clientMsgId: Bytes.newMsgId(), on: on, note: AwayNote.clean(note))
        guard await send(message, to: macId) else { throw BackendError.macOffline }
    }

    public func setHostMute(macId: String, muted: Bool, allAgents: Bool = false) async throws -> AwayMuteResult {
        let message = AwaySet(clientMsgId: Bytes.newMsgId(), on: false, muteAll: muted, allAgents: allAgents ? true : nil)
        return try await sendMute(message, macId: macId, clientMsgId: message.clientMsgId)
    }

    public func setAgentMute(macId: String, agent: String, muted: Bool) async throws -> AwayMuteResult {
        let message = AwayAgentSet(clientMsgId: Bytes.newMsgId(), agent: agent, muted: muted)
        return try await sendMute(message, macId: macId, clientMsgId: message.clientMsgId)
    }

    private static func muteKey(_ clientMsgId: String) -> String { "mute|" + clientMsgId }

    func onAwayMuteAck(_ macId: String, _ ack: AwayMuteAck) {
        deliverTodo(.mute(ack), key: Self.muteKey(ack.clientMsgId), from: macId)
    }

    /// Only the state push changes the switches. An older Mac would read a mute command as "end away".
    private func sendMute<M: WireMessage>(_ message: M, macId: String, clientMsgId: String) async throws -> AwayMuteResult {
        let reply = try await todoRequest(
            message, macId: macId, key: Self.muteKey(clientMsgId), timeout: Self.todoWriteTimeout,
            supported: { $0.agentMute }
        )
        guard case .mute(let ack) = reply else { throw BackendError.invalid("reply") }
        if ack.ok { return .ok }
        switch ack.reason {
        case "blockedByPending":
            return .blockedByPending(count: ack.count ?? 0, agents: ack.agents ?? [], firstRequestId: ack.firstRequestId)
        case "restoring": return .restoring
        case "invalidAgent": return .invalidAgent
        default: throw BackendError.invalid("reply")
        }
    }

    public func setSessionAway(macId: String, sessionId: String, setting: AwaySessionSetting, note: String?) async throws {
        try requireAwayMac(macId)
        let message = AwaySessionSet(
            clientMsgId: Bytes.newMsgId(), sessionId: sessionId, setting: setting, note: AwayNote.clean(note)
        )
        guard await send(message, to: macId) else { throw BackendError.macOffline }
    }
}

extension PhoneEngine {
    /// The Mac answers and has away mode: an older Mac would take the message for noise and the user would think it was on.
    private func requireAwayMac(_ macId: String) throws {
        guard let mac = macs[macId], mac.sync == .synced else { throw BackendError.macOffline }
        guard (mac.caps ?? mac.record.caps).away else { throw BackendError.invalid(String(localized: "This computer has no away mode.")) }
    }
}

/// The note a user types for the Agents: trimmed, and blank means none.
public enum AwayNote {
    /// The Mac keeps at most this many characters (the engine's `NOTE_MAX_CHARS`).
    public static let maxCharacters = 500

    public static func clean(_ raw: String?) -> String? {
        guard let trimmed = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !trimmed.isEmpty else { return nil }
        return String(trimmed.prefix(maxCharacters))
    }
}
