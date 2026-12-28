import SwiftUI
import AHCore
import AHProtocol

/// The sheet of the Agents tab: the form of a new task, then how that task is going.
struct NewTaskSheet: View {
    @Environment(AppStore.self) private var store

    var body: some View {
        NavigationStack {
            if let taskId = store.viewingTask {
                TaskProgressScreen(id: taskId)
            } else if let composer = store.taskComposer {
                NewTaskForm(composer: composer)
            }
        }
        .presentationDetents([.large])
        .interactiveDismissDisabled(store.viewingTask == nil && (store.taskComposer.map { $0.hasContent || $0.isSending || $0.isPreparingAttachments } ?? false))
    }
}

private struct NewTaskForm: View {
    let composer: TaskComposer

    @Environment(AppStore.self) private var store
    @Environment(\.launchOptions) private var launch
    @State private var sending = false
    @State private var problem: String?
    @State private var confirmDiscard = false
    @State private var sentTick = 0
    @State private var textFocused = false
    @State private var activeSlashQuery: SlashSuggestion?
    @State private var showSkillPicker = false
    @State private var skillSuggestionReveal = InputRevealTarget()
    @State private var dropHighlight = DropHighlightState()

    private var taskAttachmentLimitMessage: String {
        BackendError.invalid("At most \(Wire.maxReplyAttachments) attachments per task.").userMessage
    }

    private func attachmentIntake(for options: TaskOptions) -> AttachmentIntake {
        AttachmentIntake(
            state: composer.attachmentPreparation,
            remaining: { Wire.maxReplyAttachments - composer.attachments.count },
            isEnabled: { options.attachmentsSupported == true && !sending },
            preparationChanged: { id, active in composer.setAttachmentPreparation(id, active: active) }
        ) { name, mime, data, isImage in
            try composer.addAttachment(name: name, mime: mime, data: data, isImage: isImage)
        }
    }

    private func attachmentBridge(for options: TaskOptions) -> CaretAttachmentBridge {
        CaretAttachmentBridge(
            intake: attachmentIntake(for: options),
            highlight: dropHighlight,
            limitReachedMessage: taskAttachmentLimitMessage
        )
    }

    private struct SlashSuggestion {
        let query: SkillSlashHelper.Query
        let replace: @MainActor (NSRange, String) -> Bool
    }

    var body: some View {
        let state = store.state.taskOptions[composer.macId]
        let canStart = canStart
        Form {
            if store.taskMacs.count > 1 {
                Section {
                    Picker("Target computer", selection: Binding(get: { composer.macId }, set: { store.selectTaskMac($0) })) {
                        ForEach(store.taskMacs) { mac in Text(verbatim: mac.name).tag(mac.id) }
                    }
                    .accessibilityIdentifier("task-mac")
                }
            }
            switch state {
            case .ready(let options):
                if options.enabled {
                    fields(options)
                } else {
                    blockedSection(options)
                }
            case .failed(let reason):
                Section {
                    Label(TaskTexts.blocked(reason), systemImage: "exclamationmark.triangle")
                        .foregroundStyle(.orange)
                    Button("Try again") { store.reloadTaskOptions() }
                }
            case .loading, nil:
                Section {
                    HStack(spacing: 10) {
                        ProgressView()
                        Text("Asking \(macName)…").foregroundStyle(.secondary)
                    }
                }
            }
        }
        .disabled(sending)
        .navigationTitle("New task")
        .navigationBarTitleDisplayMode(.inline)
        .navigationDestination(isPresented: $showSkillPicker) {
            SkillPickerScreen(composer: composer)
        }
        .scrollDismissesKeyboard(.interactively)
        .toolbar {
            ToolbarItem(placement: .cancellationAction) {
                CancelToolbarButton { cancel() }
                    .disabled(sending)
                    .accessibilityIdentifier("task-cancel")
            }
            ToolbarItem(placement: .confirmationAction) {
                if sending {
                    ProgressView()
                } else {
                    ConfirmToolbarButton("Start", systemImage: "arrow.up", emphasized: true) { start() }
                        .disabled(!canStart)
                        .accessibilityIdentifier("task-start")
                }
            }
        }
        .confirmationDialog("Discard this task?", isPresented: $confirmDiscard, titleVisibility: .visible) {
            Button("Discard", role: .destructive) { store.dismissNewTask() }
            Button("Keep editing", role: .cancel) {}
        }
        .alert("Could not start the task", isPresented: Binding(get: { problem != nil }, set: { if !$0 { problem = nil } })) {
            Button("OK", role: .cancel) {}
        } message: {
            Text(problem ?? "")
        }
        .background { Color.clear.attachmentProblemAlert(for: composer.attachmentPreparation) }
        .sensoryFeedback(.success, trigger: sentTick)
        .onChange(of: textFocused) { _, focused in
            if !focused { activeSlashQuery = nil }
        }
        .onChange(of: store.state.taskOptions[composer.macId]) { _, _ in store.taskOptionsArrived() }
        .onAppear { store.taskOptionsArrived() }
    }

    private var macName: String {
        store.macs.first { $0.id == composer.macId }?.name ?? ""
    }

    private var canStart: Bool {
        guard case .ready(let options)? = store.state.taskOptions[composer.macId] else { return false }
        return !sending && composer.canSubmit(options: options, skillsSupported: skillsSupported, skillsState: skillsState)
    }

    private var skillsSupported: Bool { store.taskSkillsSupported(for: composer.macId) }
    private var skillsState: TaskSkillsState? { store.taskSkillsState(for: composer) }

    // MARK: fields

    @ViewBuilder
    private func fields(_ options: TaskOptions) -> some View {
        Section {
            if store.taskWorkspacesManageSupported(for: composer.macId) || store.taskWorkspaceBrowseSupported(for: composer.macId) {
                NavigationLink {
                    WorkspacePickerScreen(composer: composer)
                } label: {
                    let current = options.workspaces.first { $0.id == composer.workspaceId }
                    LabeledContent("Workspace") {
                        HStack(spacing: 4) {
                            if current?.pinned == true {
                                Image(systemName: "pin.fill").imageScale(.small).foregroundStyle(.secondary)
                            }
                            Text(verbatim: current?.label ?? String(localized: "Select a project"))
                                .lineLimit(1)
                        }
                    }
                }
                .accessibilityIdentifier("task-workspace")
            } else {
                Picker("Workspace", selection: Binding(get: { composer.workspaceId ?? "" }, set: { store.selectTaskWorkspace($0) })) {
                    ForEach(options.workspaces) { workspace in
                        VStack(alignment: .leading, spacing: 1) {
                            HStack(spacing: 4) {
                                if workspace.pinned { Image(systemName: "pin.fill").imageScale(.small).foregroundStyle(.secondary) }
                                Text(verbatim: workspace.label)
                            }
                            Text(verbatim: workspace.subtitle).font(.caption).foregroundStyle(.secondary)
                        }
                        .tag(workspace.id)
                    }
                }
                .pickerStyle(.navigationLink)
                .accessibilityIdentifier("task-workspace")
            }
        }

        Section {
            ForEach(options.agents, id: \.kind) { agent in
                AgentChoiceRow(agent: agent, selected: composer.agentKind == agent.kind) {
                    store.selectTaskAgent(agent.kind)
                }
            }
        } header: {
            Text("Agent")
        }

        markSection(options)

        modelSection(options)

        if composer.agentKind == "codex" {
            Section {
                if composer.offersSpeedControl(in: options) {
                    Toggle("Fast mode", isOn: Binding(
                        get: { composer.fastMode },
                        set: { composer.setFastMode($0, in: options) }
                    ))
                    .disabled(!composer.supportsFast(in: options))
                    .accessibilityIdentifier("task-fast")
                    if !composer.supportsFast(in: options) {
                        Text(composer.model(in: options) == nil
                             ? "Choose a model to enable Fast mode."
                             : "Fast mode is not available for this model.")
                            .font(.footnote).foregroundStyle(.secondary)
                    }
                    if composer.fastWasReset {
                        Text("Fast mode was turned off because the model is no longer available or does not support it.")
                            .font(.footnote).foregroundStyle(.secondary)
                            .accessibilityIdentifier("task-fast-reset")
                    }
                } else {
                    Text("Update AskHuman and Codex on your computer to choose a task speed.")
                        .font(.footnote).foregroundStyle(.secondary)
                        .accessibilityIdentifier("task-speed-unavailable")
                }
            } footer: {
                if composer.offersSpeedControl(in: options) {
                    Text("Fast is quicker, but uses more of your allowance. It starts off for each new task.")
                }
            }
        }

        if composer.offersMaxControl(in: options) {
            maxSection(options)
        }

        permissionSection(options)

        taskSection(options)
        taskAttachments(options)
    }

    private func taskSection(_ options: TaskOptions) -> some View {
        @Bindable var composer = composer
        let state = skillsState
        let supported = skillsSupported
        let selected = composer.selectedSkills
        let intake = attachmentIntake(for: options)
        return Section {
            if let todos = store.state.todos(macId: composer.macId, workspaceId: composer.workspaceId ?? ""), !todos.isEmpty {
                Picker("Start from", selection: $composer.todoId) {
                    Text("A new task I write").tag(String?.none)
                    ForEach(todos) { todo in
                        Text(verbatim: todo.text).lineLimit(2).tag(String?.some(todo.id))
                    }
                }
                .pickerStyle(.navigationLink)
                .accessibilityIdentifier("task-todo")
            }
            if !selected.isEmpty {
                FlowLayout {
                    ForEach(selected, id: \.self) { name in
                        skillChip(name, state: composer.skillState(for: name, skillsSupported: supported, catalogState: state))
                    }
                }
            }
            if supported {
                NavigationLink {
                    SkillPickerScreen(composer: composer)
                } label: {
                    if selected.isEmpty {
                        Label("Add Skill", systemImage: "plus")
                    } else {
                        LabeledContent("Skills", value: selected.count.formatted())
                    }
                }
                .accessibilityIdentifier("task-skills")
            }
            CaretTextView(
                placeholder: composer.todoId == nil ? String(localized: "Describe the task") : String(localized: "Anything to add? (optional)"),
                text: $composer.text, focused: $textFocused,
                lines: 4...12, identifier: "task-text", revealTarget: skillSuggestionReveal,
                onEditingChange: updateSlashQuery,
                attachmentBridge: options.attachmentsSupported == true ? attachmentBridge(for: options) : nil
            )
            .contentShape(Rectangle())
            .simultaneousGesture(TapGesture().onEnded { textFocused = true })
            .listRowBackground(
                dropHighlight.isTargeted
                    ? Color.accentColor.opacity(0.08)
                    : Color(.secondarySystemGroupedBackground)
            )
            if supported, let activeSlashQuery {
                skillSuggestions(activeSlashQuery, state: state)
                    .background(InputRevealAnchor(target: skillSuggestionReveal, part: .attachment))
            }
        } header: {
            Text("Task")
        } footer: {
            VStack(alignment: .leading, spacing: 6) {
                if composer.hasUnavailableSkills(skillsSupported: supported, catalogState: state) {
                    Label {
                        Text("Remove unavailable skills before starting the task.")
                    } icon: {
                        Image(systemName: "exclamationmark.triangle").accessibilityHidden(true)
                    }
                    .foregroundStyle(.red)
                    .accessibilityElement(children: .combine)
                    .accessibilityIdentifier("task-skills-unavailable")
                }
                if let note = TaskTexts.skillDeliveryNote(composer.deliveryMode(in: state), count: selected.count) {
                    Text(note)
                        .accessibilityIdentifier("task-skills-delivery")
                }
                if composer.charCount > TaskComposer.maxChars - 500 {
                    Text("\(composer.charCount) / \(TaskComposer.maxChars)")
                        .foregroundStyle(composer.overLimit ? Color.red : Color.secondary)
                        .monospacedDigit()
                } else {
                    Text("The Agent starts on your computer.")
                }
            }
        }
        .attachmentDropSurface(intake: intake, highlight: dropHighlight, zone: "task-section", limitReachedMessage: taskAttachmentLimitMessage)
    }

    private func updateSlashQuery(_ edit: CaretTextView.EditSnapshot) {
        activeSlashQuery = skillsSupported
            ? SkillSlashHelper.query(in: edit.text, selection: edit.selection, hasMarkedText: edit.hasMarkedText)
                .map { SlashSuggestion(query: $0, replace: edit.replace) }
            : nil
    }

    private func skillSuggestions(_ suggestion: SlashSuggestion, state: TaskSkillsState?) -> some View {
        FlowLayout {
            if case .ready(let catalog)? = state, catalog.status == "ok" {
                let matches = SkillSlashHelper.groups(in: catalog.skills, matching: suggestion.query.text)
                    .flatMap(\.skills).prefix(5)
                if matches.isEmpty && !suggestion.query.text.isEmpty {
                    Text("No matching skills")
                        .foregroundStyle(.secondary)
                        .accessibilityIdentifier("task-skill-no-match")
                }
                ForEach(matches) { skill in
                    Button {
                        if suggestion.replace(suggestion.query.range, "") { composer.addSkill(skill.name) }
                    } label: {
                        Text(verbatim: "/\(skill.name)").lineLimit(1)
                    }
                    .disabled(composer.selectedSkills.count >= Wire.maxTaskSkills && !composer.selectedSkills.contains(skill.name))
                    .accessibilityIdentifier("task-skill-suggestion-\(skill.name)")
                }
            }
            Button("Show all") {
                textFocused = false
                activeSlashQuery = nil
                showSkillPicker = true
            }
            .accessibilityIdentifier("task-skill-show-all")
        }
        .font(.subheadline)
        .buttonStyle(.bordered)
    }

    private func skillChip(_ name: String, state: SkillChipState) -> some View {
        let tint: Color
        let label: LocalizedStringKey
        switch state {
        case .checking:
            tint = .secondary
            label = "Remove /\(name), checking availability"
        case .available:
            tint = .accentColor
            label = "Remove /\(name)"
        case .unavailable:
            tint = .red
            label = "Remove /\(name), unavailable"
        }
        return Button {
            composer.removeSkill(name)
        } label: {
            HStack(spacing: 6) {
                Text(verbatim: "/\(name)").lineLimit(1)
                Image(systemName: "xmark").imageScale(.small)
            }
            .font(.subheadline.weight(.medium))
            .foregroundStyle(tint)
            .padding(.horizontal, 10)
            .frame(minHeight: 36)
            .background(tint.opacity(0.12), in: Capsule())
        }
        .buttonStyle(.borderless)
        .accessibilityLabel(Text(label))
        .accessibilityIdentifier("task-skill-chip-\(name)")
    }

    @ViewBuilder
    private func taskAttachments(_ options: TaskOptions) -> some View {
        if options.attachmentsSupported == true || !composer.attachments.isEmpty {
            let intake = attachmentIntake(for: options)
            Section {
                ForEach(composer.attachments) { attachment in
                    ReplyAttachmentRow(attachment: attachment, url: composer.url(of: attachment)) {
                        composer.removeAttachment(id: attachment.id)
                    }
                }
                if options.attachmentsSupported == true {
                    AttachmentMenu(remaining: Wire.maxReplyAttachments - composer.attachments.count,
                        identifier: "task-attach", fillsRow: true, retainedPreparation: composer.attachmentPreparation,
                        showsProblemAlert: false,
                        preparationChanged: { id, active in
                            composer.setAttachmentPreparation(id, active: active)
                        }) { name, mime, data, isImage in
                            try composer.addAttachment(name: name, mime: mime, data: data, isImage: isImage)
                        }
                        .buttonStyle(.borderless)
                        .disabled(!composer.canAttachMore || sending)
                } else {
                    Text("Update AskHuman on this computer to start tasks with attachments.")
                        .font(.footnote).foregroundStyle(.secondary)
                        .accessibilityIdentifier("task-attachments-unavailable")
                }
                if let progress = composer.uploadProgress {
                    ProgressView(value: progress)
                        .accessibilityLabel("Uploading attachments")
                        .accessibilityIdentifier("task-attachment-upload")
                }
            } header: {
                Text("Attachments")
            } footer: {
                Text("Upload up to 5 files, 10 MB each. All attachments must upload before the task starts.")
            }
            .listRowBackground(
                dropHighlight.isTargeted
                    ? Color.accentColor.opacity(0.08)
                    : Color(.secondarySystemGroupedBackground)
            )
            .attachmentDropSurface(intake: intake, highlight: dropHighlight, zone: "task-attachments", limitReachedMessage: taskAttachmentLimitMessage)
        }
    }

    /// The mark the task's session will wear: only for an Agent whose task would run in a terminal, the one route whose
    /// session the Mac can find again (`docs/specs/session-marks.md` D16).
    @ViewBuilder
    private func markSection(_ options: TaskOptions) -> some View {
        if composer.offersMark(in: options), let agent = composer.agent(in: options) {
            Section {
                NavigationLink {
                    NewTaskMarkScreen(
                        composer: composer, agent: AgentRef(kind: agent.kind, label: agent.label),
                        context: store.newTaskMarkContext(composer)
                    )
                } label: {
                    NewTaskMarkRow(mark: composer.mark(in: options), invalid: !composer.markIsValid(in: options))
                }
                .accessibilityIdentifier("task-mark")
            }
        }
    }

    /// A ready Agent can still start with its default when the Mac lists no models.
    @ViewBuilder
    private func modelSection(_ options: TaskOptions) -> some View {
        if composer.offersModelChoice(in: options) {
            Section {
                let picked = composer.model(in: options)
                NavigationLink {
                    ModelPickerScreen(composer: composer)
                } label: {
                    ModelRow(
                        value: picked?.label ?? String(localized: "Default"),
                        detail: picked == nil
                            ? (composer.defaultModel(in: options)?.label ?? String(localized: "Agent's own setting"))
                            : nil
                    )
                }
                .accessibilityIdentifier("task-model")
                if let choices = composer.effortChoices(in: options) {
                    Picker(
                        "Effort",
                        selection: Binding(get: { composer.effort(in: options) }, set: { composer.effortId = $0 })
                    ) {
                        Text(verbatim: TaskTexts.defaultEffort(choices.defaultLevel)).tag(String?.none)
                        ForEach(choices.levels, id: \.self) { level in
                            Text(verbatim: TaskTexts.effort(level)).tag(String?.some(level))
                        }
                    }
                    .pickerStyle(.menu)
                    .accessibilityIdentifier("task-effort")
                }
            }
        } else if composer.agent(in: options)?.ready == true {
            Section {
                HStack {
                    Text("Model")
                    Spacer()
                    if store.isRefreshingTaskModels(for: composer.macId) {
                        ProgressView()
                    } else {
                        Button("Refresh", systemImage: "arrow.clockwise") {
                            store.refreshTaskModels()
                        }
                        .buttonStyle(.borderless)
                        .accessibilityIdentifier("task-model-refresh")
                    }
                }
            } footer: {
                Text("The model list could not be read. The Agent's default model will be used.")
            }
        }
    }

    /// Cursor on the old request-based plan: Max mode is billed at API rates, so it is off for every
    /// task unless allowed here, and a model that cannot run without Max does not start without it.
    @ViewBuilder
    private func maxSection(_ options: TaskOptions) -> some View {
        let name = composer.model(in: options)?.label
            ?? composer.defaultModel(in: options)?.label
            ?? String(localized: "Agent's own setting")
        Section {
            Toggle("Allow Max", isOn: Binding(
                get: { composer.allowMax },
                set: { composer.setAllowMax($0, in: options) }
            ))
            .accessibilityIdentifier("task-max")
            VStack(alignment: .leading, spacing: 2) {
                Text("Will use: \(name)")
                switch composer.maxRequired(in: options) {
                case true?:
                    Text("Needs Max").font(.caption).foregroundStyle(.orange)
                case false?:
                    Text("No Max needed").font(.caption).foregroundStyle(.secondary)
                case nil:
                    Text("Whether it needs Max is unknown").font(.caption).foregroundStyle(.secondary)
                }
            }
            .accessibilityElement(children: .combine)
            .accessibilityIdentifier("task-max-verdict")
            if composer.isBlockedByMax(in: options) {
                Label("\(name) needs Max. Turn on Allow Max, or choose another model.", systemImage: "exclamationmark.triangle")
                    .font(.footnote)
                    .foregroundStyle(.red)
                    .accessibilityIdentifier("task-max-blocked")
            }
        } footer: {
            Text("On the old request-based plan, Max is billed at API rates. Your computer keeps Max off for each new task unless you allow it.")
        }
    }

    @ViewBuilder
    private func permissionSection(_ options: TaskOptions) -> some View {
        Section {
            switch options.permissionMode {
            case "yolo":
                Label("Your computer lets new tasks skip permission prompts.", systemImage: "exclamationmark.shield")
                    .foregroundStyle(.orange)
            case "agentDefault":
                Label("The Agent asks before it acts, as its own settings say.", systemImage: "hand.raised")
            default:
                if composer.offersPermissionChoice(in: options) {
                    PermissionChoiceRow(
                        title: "Ask before acting", detail: "The Agent asks you before it runs commands or changes files.",
                        symbol: "hand.raised", tint: .accentColor, selected: composer.permissionChoice == .standard
                    ) { composer.permissionChoice = .standard }
                    .accessibilityIdentifier("task-permission-default")
                    PermissionChoiceRow(
                        title: "Skip permission prompts", detail: "The Agent runs commands and changes files without asking. Use it only for tasks you trust.",
                        symbol: "exclamationmark.shield", tint: .red, selected: composer.permissionChoice == .yolo
                    ) { composer.permissionChoice = .yolo }
                    .accessibilityIdentifier("task-permission-yolo")
                } else {
                    Label("This Agent follows its own permission settings.", systemImage: "hand.raised")
                }
            }
        } header: {
            Text("Permissions")
        } footer: {
            if composer.offersPermissionChoice(in: options), composer.permissionChoice == nil {
                Text("Choose how the Agent may act.")
            }
        }
    }

    private func blockedSection(_ options: TaskOptions) -> some View {
        Section {
            Label(TaskTexts.blocked(options.blocked), systemImage: "exclamationmark.triangle")
                .foregroundStyle(.orange)
            if options.blocked == "noWorkspace",
               store.taskWorkspaceBrowseSupported(for: composer.macId) {
                NavigationLink("Browse Mac folders") {
                    WorkspaceBrowseScreen(composer: composer)
                }
            }
            if options.blocked == "noWorkspace",
               store.taskWorkspacesManageSupported(for: composer.macId),
               let hidden = options.hiddenWorkspaces, !hidden.isEmpty {
                NavigationLink("Manage hidden workspaces") {
                    WorkspacePickerScreen(composer: composer, initialShowHidden: true)
                }
            }
        }
    }

    // MARK: actions

    private func cancel() {
        if composer.hasContent { confirmDiscard = true } else { store.dismissNewTask() }
    }

    private func start() {
        guard !sending, canStart else { return }
        sending = true
        Task {
            defer { sending = false }
            // Starting an Agent on a Mac is the one thing here that asks who is holding the phone.
            if !launch.mock {
                let allowed = await BiometricGate.confirm(reason: String(localized: "Confirm that it is you before an Agent is started on your computer."))
                guard allowed else { return }
            }
            do {
                if let id = try await store.createTask() {
                    sentTick += 1
                    store.presentTaskProgress(id)
                }
            } catch {
                if case BackendError.rejected(let reason) = error { problem = TaskTexts.failure(reason) }
                else { problem = error.userMessage }
            }
        }
    }
}

// MARK: rows

/// The model row: what is picked on the right, what "Default" stands for underneath while nothing is.
private struct ModelRow: View {
    let value: String
    let detail: String?

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: 8) {
            VStack(alignment: .leading, spacing: 2) {
                Text("Model")
                if let detail {
                    Text(verbatim: detail)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
            }
            Spacer(minLength: 8)
            Text(verbatim: value)
                .foregroundStyle(.secondary)
                .lineLimit(1)
        }
    }
}

private struct AgentChoiceRow: View {
    let agent: AgentOption
    let selected: Bool
    var choose: () -> Void

    var body: some View {
        Button(action: choose) {
            HStack(spacing: 12) {
                AgentBadge(agent: AgentRef(kind: agent.kind, label: agent.label), size: 32)
                    .opacity(agent.ready ? 1 : 0.4)
                VStack(alignment: .leading, spacing: 1) {
                    Text(verbatim: agent.label).foregroundStyle(agent.ready ? Color.primary : Color.secondary)
                    if !agent.ready, let reason = agent.reason, !reason.isEmpty {
                        Text(verbatim: reason).font(.caption).foregroundStyle(.secondary)
                    } else if !agent.subtitle.isEmpty {
                        Text(verbatim: agent.subtitle).font(.caption).foregroundStyle(.secondary)
                    }
                }
                Spacer(minLength: 0)
                if selected {
                    Image(systemName: "checkmark").foregroundStyle(Color.accentColor).fontWeight(.semibold)
                }
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(!agent.ready)
        .accessibilityAddTraits(selected ? .isSelected : [])
        .accessibilityIdentifier("task-agent-\(agent.kind)")
    }
}

private struct PermissionChoiceRow: View {
    let title: LocalizedStringKey
    let detail: LocalizedStringKey
    let symbol: String
    let tint: Color
    let selected: Bool
    var choose: () -> Void

    var body: some View {
        Button(action: choose) {
            HStack(alignment: .top, spacing: 12) {
                Image(systemName: symbol)
                    .foregroundStyle(tint)
                    .frame(width: 24)
                VStack(alignment: .leading, spacing: 2) {
                    Text(title).foregroundStyle(Color.primary)
                    Text(detail).font(.caption).foregroundStyle(.secondary)
                }
                Spacer(minLength: 0)
                Image(systemName: selected ? "largecircle.fill.circle" : "circle")
                    .foregroundStyle(selected ? tint : Color.secondary)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

private struct WorkspacePickerScreen: View {
    let composer: TaskComposer
    var initialShowHidden: Bool = false

    @Environment(AppStore.self) private var store
    @Environment(\.dismiss) private var dismiss
    @State private var query = ""
    @State private var showHidden: Bool
    @State private var busyWorkspaceId: String?
    @State private var editError: String?

    init(composer: TaskComposer, initialShowHidden: Bool = false) {
        self.composer = composer
        self.initialShowHidden = initialShowHidden
        self._showHidden = State(initialValue: initialShowHidden)
    }

    private var options: TaskOptions? {
        guard case .ready(let opts)? = store.state.taskOptions[composer.macId] else { return nil }
        return opts
    }

    private var canManage: Bool {
        store.taskWorkspacesManageSupported(for: composer.macId)
    }

    private func matches(_ workspace: WorkspaceOption) -> Bool {
        let needle = query.trimmingCharacters(in: .whitespacesAndNewlines)
        if needle.isEmpty { return true }
        return workspace.label.localizedCaseInsensitiveContains(needle)
            || workspace.subtitle.localizedCaseInsensitiveContains(needle)
    }

    var body: some View {
        let visible = (options?.workspaces ?? []).filter(matches)
        let pinned = visible.filter(\.pinned)
        let recent = visible.filter { !$0.pinned }
        let hidden = (options?.hiddenWorkspaces ?? []).filter(matches)

        List {
            if let editError {
                Section {
                    Label(editError, systemImage: "exclamationmark.triangle")
                        .foregroundStyle(.red)
                }
            }
            if !pinned.isEmpty {
                Section("Pinned") {
                    ForEach(pinned) { workspace in workspaceRow(workspace) }
                }
            }
            if !recent.isEmpty {
                Section(pinned.isEmpty ? "" : "Recent projects") {
                    ForEach(recent) { workspace in workspaceRow(workspace) }
                }
            }
            if canManage, !hidden.isEmpty {
                Section {
                    DisclosureGroup(isExpanded: $showHidden) {
                        ForEach(hidden) { workspace in hiddenWorkspaceRow(workspace) }
                    } label: {
                        Text("Hidden (\(hidden.count))")
                            .foregroundStyle(.secondary)
                    }
                }
            }
            if visible.isEmpty && (!canManage || hidden.isEmpty) {
                Text("No results").foregroundStyle(.secondary)
            }
        }
        .navigationTitle("Workspace")
        .navigationBarTitleDisplayMode(.inline)
        .searchable(text: $query, prompt: "Search projects")
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                if store.taskWorkspaceBrowseSupported(for: composer.macId) {
                    NavigationLink {
                        WorkspaceBrowseScreen(composer: composer) {
                            dismiss()
                        }
                    } label: {
                        Image(systemName: "folder.badge.plus")
                    }
                    .disabled(busyWorkspaceId != nil)
                }
                Button {
                    store.reloadTaskOptions()
                } label: {
                    Image(systemName: "arrow.clockwise")
                }
                .disabled(busyWorkspaceId != nil)
            }
        }
    }

    @ViewBuilder
    private func workspaceRow(_ workspace: WorkspaceOption) -> some View {
        let selected = composer.workspaceId == workspace.id
        Button {
            store.selectTaskWorkspace(workspace.id)
            dismiss()
        } label: {
            HStack(spacing: 10) {
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 4) {
                        if workspace.pinned {
                            Image(systemName: "pin.fill").imageScale(.small).foregroundStyle(.secondary)
                        }
                        Text(verbatim: workspace.label).foregroundStyle(Color.primary)
                    }
                    if !workspace.subtitle.isEmpty {
                        Text(verbatim: workspace.subtitle).font(.caption).foregroundStyle(.secondary)
                    }
                }
                Spacer(minLength: 0)
                if busyWorkspaceId == workspace.id {
                    ProgressView()
                } else if selected {
                    Image(systemName: "checkmark").foregroundStyle(.tint)
                }
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(busyWorkspaceId != nil)
        .swipeActions(edge: .leading, allowsFullSwipe: true) {
            if canManage {
                Button {
                    performEdit(workspace.id, op: workspace.pinned ? .unpin : .pin)
                } label: {
                    Label(workspace.pinned ? "Unpin" : "Pin", systemImage: workspace.pinned ? "pin.slash" : "pin")
                }
                .tint(.orange)
            }
        }
        .swipeActions(edge: .trailing, allowsFullSwipe: false) {
            if canManage {
                Button(role: .destructive) {
                    performEdit(workspace.id, op: .forget)
                } label: {
                    Label("Remove", systemImage: "trash")
                }
                Button {
                    performEdit(workspace.id, op: .hide)
                } label: {
                    Label("Hide", systemImage: "eye.slash")
                }
                .tint(.gray)
            }
        }
        .contextMenu {
            if canManage {
                Button {
                    performEdit(workspace.id, op: workspace.pinned ? .unpin : .pin)
                } label: {
                    Label(workspace.pinned ? "Unpin" : "Pin", systemImage: workspace.pinned ? "pin.slash" : "pin")
                }
                Button {
                    performEdit(workspace.id, op: .hide)
                } label: {
                    Label("Hide", systemImage: "eye.slash")
                }
                Button(role: .destructive) {
                    performEdit(workspace.id, op: .forget)
                } label: {
                    Label("Remove from list", systemImage: "trash")
                }
            }
        }
    }

    @ViewBuilder
    private func hiddenWorkspaceRow(_ workspace: WorkspaceOption) -> some View {
        HStack(spacing: 10) {
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: workspace.label).foregroundStyle(.secondary)
                if !workspace.subtitle.isEmpty {
                    Text(verbatim: workspace.subtitle).font(.caption).foregroundStyle(.secondary)
                }
            }
            Spacer(minLength: 0)
            if busyWorkspaceId == workspace.id {
                ProgressView()
            } else {
                Button("Unhide") {
                    performEdit(workspace.id, op: .unhide)
                }
                .buttonStyle(.borderless)
            }
        }
        .swipeActions(edge: .trailing, allowsFullSwipe: false) {
            Button(role: .destructive) {
                performEdit(workspace.id, op: .forget)
            } label: {
                Label("Remove", systemImage: "trash")
            }
        }
    }

    private func performEdit(_ workspaceId: String, op: TaskWorkspaceEditOp) {
        guard busyWorkspaceId == nil else { return }
        busyWorkspaceId = workspaceId
        editError = nil
        let macId = composer.macId
        Task {
            defer { busyWorkspaceId = nil }
            do {
                _ = try await store.editTaskWorkspace(macId: macId, workspaceId: workspaceId, op: op)
            } catch {
                editError = (error as? BackendError)?.userMessage ?? error.localizedDescription
            }
        }
    }
}

private struct WorkspaceBrowseScreen: View {
    let composer: TaskComposer
    var onFinished: (() -> Void)? = nil

    @Environment(AppStore.self) private var store
    @Environment(\.dismiss) private var dismiss
    @State private var currentToken: String?
    @State private var query = ""
    @State private var loading = true
    @State private var addingToken: String?
    @State private var result: TaskWorkspaceBrowseResult?
    @State private var errorMessage: String?

    var body: some View {
        let breadcrumb = result?.breadcrumb ?? []
        List {
            if let errorMessage {
                Section {
                    Label(errorMessage, systemImage: "exclamationmark.triangle")
                        .foregroundStyle(.red)
                }
            }
            if let activeToken = result?.currentToken, result?.currentAlreadyAdded != true {
                Section {
                    Button {
                        add(token: activeToken, pin: false)
                    } label: {
                        Label("Use this folder", systemImage: "checkmark.circle")
                    }
                    .disabled(loading || addingToken != nil)
                    Button {
                        add(token: activeToken, pin: true)
                    } label: {
                        Label("Add & pin", systemImage: "pin")
                    }
                    .disabled(loading || addingToken != nil)
                }
            }
            if loading {
                HStack(spacing: 10) {
                    ProgressView()
                    Text("Loading…").foregroundStyle(.secondary)
                }
            } else if let entries = result?.entries, !entries.isEmpty {
                Section {
                    ForEach(entries) { entry in
                        HStack(spacing: 10) {
                            Button {
                                if entry.hasChildren {
                                    query = ""
                                    Task { await fetch(dirToken: entry.dirToken, filter: "") }
                                } else if !entry.alreadyAdded {
                                    add(token: entry.dirToken, pin: false)
                                }
                            } label: {
                                HStack(spacing: 8) {
                                    Image(systemName: entry.isGitRepo ? "folder.fill.badge.gearshape" : "folder")
                                        .foregroundStyle(entry.isGitRepo ? Color.accentColor : Color.secondary)
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(verbatim: entry.label).foregroundStyle(Color.primary)
                                        if entry.isGitRepo || entry.alreadyAdded {
                                            Text(entry.alreadyAdded ? "Added" : "Git")
                                                .font(.caption2)
                                                .foregroundStyle(.secondary)
                                        }
                                    }
                                    Spacer(minLength: 0)
                                    if entry.hasChildren {
                                        Image(systemName: "chevron.right").font(.caption).foregroundStyle(.secondary)
                                    }
                                }
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                            .disabled(addingToken != nil)
                            if addingToken == entry.dirToken {
                                ProgressView()
                            } else if !entry.alreadyAdded {
                                Button {
                                    add(token: entry.dirToken, pin: false)
                                } label: {
                                    Image(systemName: "plus.circle.fill")
                                }
                                .buttonStyle(.borderless)
                                .disabled(addingToken != nil)
                            }
                        }
                    }
                } footer: {
                    if result?.truncated == true {
                        Text("Showing the first 100 folders. Filter to narrow results.")
                    }
                }
            } else {
                Text("No subfolders here.").foregroundStyle(.secondary)
            }
        }
        .navigationTitle(breadcrumb.isEmpty ? "Browse Mac folders" : breadcrumb.joined(separator: " / "))
        .navigationBarTitleDisplayMode(.inline)
        .searchable(text: $query, prompt: "Filter folders")
        .onChange(of: query) { _, next in
            Task { await fetch(dirToken: currentToken, filter: next) }
        }
        .toolbar {
            if !breadcrumb.isEmpty {
                ToolbarItem(placement: .topBarTrailing) {
                    Button {
                        let parent = breadcrumb.count <= 1 ? nil : result?.parentToken
                        query = ""
                        Task { await fetch(dirToken: parent, filter: "") }
                    } label: {
                        Image(systemName: "arrow.up.to.line")
                    }
                    .disabled(loading || addingToken != nil)
                }
            }
        }
        .task { await fetch(dirToken: nil, filter: "") }
    }

    private func fetch(dirToken: String?, filter: String) async {
        loading = true
        errorMessage = nil
        do {
            result = try await store.browseTaskWorkspaces(
                macId: composer.macId, dirToken: dirToken, query: filter.isEmpty ? nil : filter
            )
            currentToken = dirToken
        } catch {
            errorMessage = (error as? BackendError)?.userMessage ?? error.localizedDescription
        }
        loading = false
    }

    private func add(token: String, pin: Bool) {
        guard addingToken == nil else { return }
        addingToken = token
        errorMessage = nil
        let macId = composer.macId
        Task {
            defer { addingToken = nil }
            do {
                let res = try await store.addTaskWorkspace(macId: macId, dirToken: token, pin: pin)
                if let ws = res.workspace {
                    store.selectTaskWorkspace(ws.id)
                }
                dismiss()
                onFinished?()
            } catch {
                errorMessage = (error as? BackendError)?.userMessage ?? error.localizedDescription
            }
        }
    }
}
