import SwiftUI
import AHCore

/// The same list serves the phone and the wide layout. Each row resumes only its own Mac.
struct MuteStrip: View {
    @Environment(AppStore.self) private var store

    var body: some View {
        VStack(spacing: 6) {
            ForEach(store.away.mutedMacs) { mac in
                MuteStripRow(mac: mac)
            }
        }
        .pageMargins()
    }
}

private struct MuteStripRow: View {
    let mac: AwayOverview.Entry
    @Environment(AppStore.self) private var store
    @State private var mute = MuteChange()

    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: "bell.slash.fill")
                .symbolRenderingMode(.monochrome)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: mac.name)
                    .font(.subheadline.weight(.semibold))
                    .lineLimit(1)
                if mac.isHostMuted {
                    Text("All Agents muted")
                } else {
                    Text("Muted · \(mac.mutedAgents.map(AgentStyle.label).formatted(.list(type: .and)))")
                }
            }
            .font(.caption)
            Spacer(minLength: 0)
            Button("Resume") {
                mute.set(store: store, macId: mac.id, muted: false, allAgents: mac.resumeClearsAgentMutes)
            }
            .font(.subheadline.weight(.semibold))
            .buttonStyle(.bordered)
            .tint(.primary)
            .disabled(mute.sending)
            .accessibilityIdentifier("mute-resume-\(mac.id)")
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .background(Color(.systemYellow).opacity(0.2), in: RoundedRectangle(cornerRadius: 14))
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("mute-strip-\(mac.id)")
        .muteAlert(mute, macId: mac.id, store: store)
    }
}

/// The detail switches and the strip share the Mac's verdict. No local inbox count gates a command.
@MainActor
@Observable
final class MuteChange {
    struct Problem {
        let message: String
        var showInbox = false
        var firstRequestId: String?
    }

    private(set) var sending = false
    var problem: Problem?

    static func pendingMessage(_ count: Int) -> String {
        String(localized: "Resolve \(count) pending requests in the Inbox before muting.")
    }

    func set(store: AppStore, macId: String, agent: String? = nil, muted: Bool, allAgents: Bool = false) {
        guard !sending else { return }
        sending = true
        Task {
            defer { sending = false }
            do {
                let result: AwayMuteResult
                if let agent {
                    result = try await store.setAgentMute(macId: macId, agent: agent, muted: muted)
                } else {
                    result = try await store.setHostMute(macId: macId, muted: muted, allAgents: allAgents)
                }
                switch result {
                case .ok: break
                case .blockedByPending(let count, let agents, let firstRequestId):
                    let message = count > 0 ? Self.pendingMessage(count) : String(localized: "Resolve pending requests in the Inbox before muting.")
                    let names = agents.map(AgentStyle.label).formatted(.list(type: .and))
                    problem = Problem(
                        message: names.isEmpty ? message : "\(names)\n\(message)",
                        showInbox: true, firstRequestId: firstRequestId
                    )
                case .restoring:
                    problem = Problem(
                        message: String(localized: "AskHuman is restoring requests on this Mac. Try again when it finishes."),
                        showInbox: store.muteBlockingCount(macId: macId) > 0
                    )
                case .invalidAgent:
                    problem = Problem(message: String(localized: "This Mac does not recognize that Agent."))
                }
            } catch BackendError.macOffline {
                problem = Problem(message: String(localized: "The Mac is offline. Try again when it is back."))
            } catch BackendError.rejected("unsupported") {
                problem = Problem(message: String(localized: "Update AskHuman on this Mac to control Agent mute settings from your phone."))
            } catch {
                problem = Problem(message: String(localized: "The Mac did not confirm that. The list shows what it has now."))
            }
        }
    }
}

extension View {
    @MainActor
    func muteAlert(_ change: MuteChange, macId: String, store: AppStore) -> some View {
        alert("Could not change mute settings", isPresented: Binding(
            get: { change.problem != nil }, set: { if !$0 { change.problem = nil } }
        ), presenting: change.problem) { problem in
            if problem.showInbox {
                Button("Go to Inbox") { store.showMuteInbox(macId: macId, firstRequestId: problem.firstRequestId) }
            }
            Button("OK", role: .cancel) {}
        } message: { problem in
            Text(verbatim: problem.message)
        }
    }
}
