/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

import com.top_logic.ai.chat.api.ChatCapabilities;
import com.top_logic.ai.chat.api.ChatTranscripts;
import com.top_logic.ai.chat.api.ConversationFrames;
import com.top_logic.ai.chat.backend.BackendFeatures;
import com.top_logic.ai.chat.backend.ConversationBackendService;
import com.top_logic.ai.chat.api.messages.ChatCapabilitiesResponse;
import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.view.ChatConversationElement.Actions;
import com.top_logic.ai.chat.view.ChatConversationElement.AgentCommand;
import com.top_logic.ai.chat.view.ChatConversationElement.Config;
import com.top_logic.ai.chat.view.ChatConversationElement.Context;
import com.top_logic.ai.chat.view.ChatConversationElement.Controls;
import com.top_logic.ai.chat.view.ChatConversationElement.Fact;
import com.top_logic.ai.chat.view.ChatConversationElement.HeaderCommands;
import com.top_logic.ai.chat.view.ChatConversationElement.Mention;
import com.top_logic.ai.chat.view.ChatConversationElement.Prompt;
import com.top_logic.ai.chat.view.ChatConversationElement.Prompts;
import com.top_logic.ai.chat.view.ChatConversationElement.Selection;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.Logger;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.listener.Registration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactParam;
import com.top_logic.layout.react.control.button.ButtonDisplayMode;
import com.top_logic.layout.react.control.button.CommandPlacement;
import com.top_logic.layout.react.control.layout.ReactToolbarControl;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.command.CommandCliqueService;
import com.top_logic.layout.view.command.CommandScope;
import com.top_logic.layout.view.command.ToolbarBuilder;
import com.top_logic.layout.view.command.ViewCommand;
import com.top_logic.layout.view.command.ViewCommandModel;
import com.top_logic.layout.view.command.ViewCommands;
import com.top_logic.layout.view.form.StateHandler;
import com.top_logic.layout.view.model.RowSourceObserver;
import com.top_logic.layout.view.model.TracedComputationObserver;
import com.top_logic.layout.view.security.AccessChecks;
import com.top_logic.layout.view.security.SecuredObject;
import com.top_logic.layout.view.security.UnitAccess;
import com.top_logic.layout.view.security.UnitAccess.Display;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.model.TLObject;
import com.top_logic.util.TLContextManager;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.security.DiscoverRight;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.ai.core.agent.environment.AgentFact;
import com.top_logic.ai.core.agent.environment.EnvironmentFact;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.execution.model.TlAiExecutionFactory;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.util.TLContext;

/**
 * React control for {@code <chat-conversation/>}.
 *
 * <p>
 * The {@code input} channel holds the open session, mapped by {@link ChatSessionIds}, and nothing
 * else does: the commands and runs of this control refer to it, a first send writes the chat it
 * creates onto it, and deleting the chat shown writes a new conversation there. An optional
 * {@code busy} channel is written from the browser while the agent works. Prompt improvement is a
 * composer concern: this control names its agent.
 * </p>
 *
 * <p>
 * The four turn settings - {@code agent}, {@code model}, {@code effort}, {@code mcp-servers} - are
 * two-way: the browser reports what the user picked with one
 * {@link #CMD_PUBLISH_TURN_SETTINGS} command and this control writes it onto the channels, while a write
 * from outside is pushed into the control state for the composer to follow. A value the acting
 * account may not be given is refused by {@link ChatTurnChannels} and the composer's own value is
 * written back, so the channel never claims a setting the composer is not showing.
 * </p>
 *
 * <p>
 * The {@code present} option goes the other way: the channels it names are registered on the
 * {@link ChatWindowOffers} of this control, which is what makes them reachable from an agent run in this window
 * ({@link com.top_logic.ai.chat.tools.ChatPresentTool}). Deny by default, and registered only while
 * this control is displayed.
 * </p>
 *
 * <p>
 * The {@code agent-commands} are offered on the {@link ChatWindowOffers} the same way, as {@link PageCommand}s built
 * in this control's view context, which is what lets an agent run in this window run them
 * ({@link com.top_logic.ai.chat.tools.ChatCommandTool}).
 * </p>
 *
 * <p>
 * The composer's unsent text belongs to the conversation and the account (see {@link ChatControl});
 * {@code reference} and {@code quote} are read-only and turn a written model object or passage into
 * one atomic reference token in that text.
 * </p>
 */
public class ChatConversationControl extends ChatControl {

	/**
	 * State key of the agents, models and MCP servers the acting account may choose from
	 * ({@link ChatCapabilities}), computed on every render.
	 */
	public static final String STATE_CAPABILITIES = "capabilities";

	/**
	 * State key: whether the conversation shown may only be read - the acting account may not write
	 * it, or the element's {@link ChatConversationElement.Config#getWritable() writable} function
	 * refuses it. The browser then shows no input line and no action that changes the conversation.
	 * A new conversation, which has no session yet, is read-only when the function refuses to begin
	 * one about the object in the element's {@link ChatConversationElement.Config#getSubject()
	 * subject} channel; it is decided again when the channel changes.
	 */
	public static final String STATE_READ_ONLY = "readOnly";

	/**
	 * State key: what a conversation about the subject of the element offers
	 * ({@link ConversationBackendService#featuresFor(TLStructuredType)} for the type of the object
	 * in the {@link ChatConversationElement.Config#getSubject() subject} channel), written when the
	 * control is built and whenever the channel changes. The browser offers these controls in a chat
	 * that shows no conversation yet; without a subject, the ones of the framework's own agent.
	 */
	public static final String STATE_SUBJECT_FEATURES = "subjectFeatures";

	/**
	 * State key: whether the {@code input} channel holds no conversation at all, not even a new one,
	 * so that there is nothing to write a message into.
	 */
	public static final String STATE_NONE_CHOSEN = "noneChosen";

	/**
	 * State key: the title of the stored conversation shown, whoever owns it; empty for a new
	 * conversation and for none. Written again when the conversation is renamed.
	 */
	public static final String STATE_TITLE = "conversationTitle";

	/** State: the agent written to the {@code agent} channel, for the composer to follow. */
	public static final String STATE_AGENT_SELECTED = "agentSelected";

	/** State: the model written to the {@code model} channel, for the composer to follow. */
	public static final String STATE_MODEL_SELECTED = "modelSelected";

	/** State: the effort level written to the {@code effort} channel, for the composer to follow. */
	public static final String STATE_EFFORT_SELECTED = "effortSelected";

	/** State: the MCP servers written to the {@code mcp-servers} channel, for the composer to follow. */
	public static final String STATE_MCP_SELECTED = "mcpSelected";

	/**
	 * State: all settings of the next turn the composer has to show, under the names of the arguments
	 * of {@link #CMD_PUBLISH_TURN_SETTINGS}, with an empty name for a setting that is not made.
	 *
	 * <p>
	 * Written where a channel does not take what the user picked: the composer shows the pick
	 * already, and goes back to what is in force. The entry {@link #WRITE_SEQ} tells one write from
	 * the next, since the composer has to go back to the same settings each time.
	 * </p>
	 */
	public static final String STATE_TURN_SETTINGS_WRITE = "turnSettingsWrite";

	/** Entry of a state that the composer follows whenever it is written: the number of the write. */
	static final String WRITE_SEQ = "seq";

	/** Command: the composer reports the settings of the next turn. */
	public static final String CMD_PUBLISH_TURN_SETTINGS = "publishTurnSettings";

	/** Argument of {@link #CMD_PUBLISH_TURN_SETTINGS}: the name of the agent, empty for none. */
	public static final String ARG_AGENT = "agent";

	/** Argument of {@link #CMD_PUBLISH_TURN_SETTINGS}: the name of the model, empty for none. */
	public static final String ARG_MODEL = "model";

	/** Argument of {@link #CMD_PUBLISH_TURN_SETTINGS}: the effort level, empty for none. */
	public static final String ARG_EFFORT = "effort";

	/** Argument of {@link #CMD_PUBLISH_TURN_SETTINGS}: the names of the attached MCP servers. */
	public static final String ARG_MCP_SERVERS = "mcpServers";

	private final ViewChannel _busyChannel;

	/** The {@link ChatConversationElement.Config#getWritable()} function, <code>null</code> for none. */
	private final ChatConversationElement.Config.Writable _writable;

	/**
	 * The {@link ChatConversationElement.Config#getSubject()} channel, <code>null</code> when the
	 * element wires none.
	 */
	private final ViewChannel _subjectChannel;

	/**
	 * Decides {@link #STATE_READ_ONLY} for the session shown, and decides it again when a commit
	 * changes a value the decision read.
	 */
	private final TracedComputationObserver<Boolean> _readOnly;

	/** Reads {@link #STATE_TITLE} of the session shown, and reads it again when it is renamed. */
	private final TracedComputationObserver<String> _title;

	/**
	 * Creates the subject of a conversation with its first message, see
	 * {@link Config#getSubjectFactory()}; <code>null</code> for none.
	 */
	private final ChatSubjectFactory _subjectFactory;

	/** The account's chat list, as the browser is told it. */
	private final SessionListWatch _sessions;

	private final ViewChannel _agentChannel;

	private final ViewChannel _modelChannel;

	private final ViewChannel _effortChannel;

	private final ViewChannel _mcpChannel;

	private final boolean[] _applyingFromChannel = { false };

	/**
	 * How many objects have been written to the {@code reference} channel, so the browser can tell a
	 * new write from the one it has already inserted.
	 *
	 * <p>
	 * A channel does not notify when it is written the value it already holds, but it does notify for
	 * A, B, A - and the third write pushes the same token as the first. Without a counter the browser
	 * would see unchanged state and insert nothing.
	 * </p>
	 */
	private int _referenceWrites;

	/**
	 * The same count for the {@code quote} channel, kept apart from the reference one so that a
	 * write of either channel is a write of its own.
	 *
	 * <p>
	 * Two counters and two state slots, because one slot fed by two channels would lose a token: a
	 * page that clears its quote channel in the same request in which it writes a reference would
	 * overwrite the pending write before the browser ever saw it.
	 * </p>
	 */
	private int _quoteWrites;

	/**
	 * What the composer last reported it is set to, so a channel write can be judged against the
	 * agent in force and corrected back to what the user is looking at.
	 *
	 * <p>
	 * {@link TurnSettings#NONE} until the browser has said - a control lives from the first render, the
	 * store from the first mount.
	 * </p>
	 */
	private TurnSettings _shown = TurnSettings.NONE;

	/** Numbers the writes of {@link #STATE_TURN_SETTINGS_WRITE}. */
	private int _settingsWrites;

	/**
	 * What the next turn runs with, {@code null} for a setting that is not made.
	 */
	private record TurnSettings(String agent, String model, String effort, List<String> mcpServers) {

		/** Nothing was reported yet. */
		static final TurnSettings NONE = new TurnSettings(null, null, null, null);
	}

	private Mention.Rows _mentionRows;

	private LabelProvider _mentionLabel;

	private LabelProvider _mentionText;

	private int _mentionLimit;

	/**
	 * What this page states about the situation, in the order it reaches the model: the
	 * {@code <selection/>} first, then the {@code <context>} facts as configured. Empty when the
	 * element states nothing, which is every one of them until it is configured.
	 */
	private final List<ContextEntry> _facts = new ArrayList<>();

	/** The channels whose values are the leading arguments of every fact expression. */
	private final List<ViewChannel> _factInputs = new ArrayList<>();

	/**
	 * The first questions this page offers, in the order they are shown. Empty when the element
	 * configures no {@code <prompts>}.
	 */
	private final List<PromptSpec> _prompts = new ArrayList<>();

	/**
	 * State: the cards of the {@code <prompts>} the acting user is offered, in their order, each a
	 * map of {@link #PROMPT_LABEL}, {@link #PROMPT_ICON} and {@link #PROMPT_TEXT}.
	 */
	public static final String STATE_PROMPTS = "prompts";

	/** Field of a card in {@link #STATE_PROMPTS}: what the card says. */
	public static final String PROMPT_LABEL = "label";

	/** Field of a card in {@link #STATE_PROMPTS}: the encoded icon of the card. */
	public static final String PROMPT_ICON = "icon";

	/** Field of a card in {@link #STATE_PROMPTS}: the text a click puts into the composer. */
	public static final String PROMPT_TEXT = "text";

	/** The channels whose values are the leading arguments of every prompt expression. */
	private final List<ViewChannel> _promptInputs = new ArrayList<>();

	/**
	 * What this conversation offers the agent, as pairs of offer and withdrawal: the channels it may
	 * present on, the page commands, the subject and the facts. See {@link #offersToAgent()}.
	 */
	private final List<Runnable[]> _offers = new ArrayList<>();

	/** Whether {@link #_offers} are offered now. */
	private boolean _offering;

	/**
	 * State: the toolbar of the {@link Config#getCommands() commands} at the end of the head of the
	 * transcript; absent without commands.
	 */
	public static final String HEADER_COMMANDS = "headerCommands";

	/** The dock this conversation is in, <code>null</code> outside a dock. */
	private ChatDockScope _dock;

	/**
	 * Creates a {@link ChatConversationControl}, instantiating its
	 * {@link Config#getAgentCommands() agent commands} on its own.
	 */
	public ChatConversationControl(ViewContext context, Config config) {
		this(context, config,
			ChatConversationElement.instantiateAgentCommands(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
				config),
			HeaderCommands.instantiate(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config),
			ChatConversationElement.promptAccess(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config),
			ChatConversationElement.Functions.instantiate(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
				config));
	}

	/**
	 * Creates a {@link ChatConversationControl}.
	 *
	 * @param agentCommands
	 *        The commands instantiated from {@link Config#getAgentCommands()}, in their order.
	 * @param headerCommands
	 *        The commands instantiated from {@link Config#getCommands()}, in their order.
	 * @param promptAccess
	 *        The access checks of the {@link Config#getPrompts() cards}, one per card in their order,
	 *        {@code null} for a card without one.
	 * @param functions
	 *        The functions instantiated from the configuration.
	 */
	public ChatConversationControl(ViewContext context, Config config, List<ViewCommand> agentCommands,
			HeaderCommands headerCommands, List<UnitAccess> promptAccess, ChatConversationElement.Functions functions) {
		// The conversation is the session on the element's input channel.
		super(context, blankToDefault(config.getReactElement(), "TLChatConversation"),
			context.resolveChannel(config.getInput()));
		setCssClass(config.getCssClass());

		String configuredImprover = blankToNull(config.getPromptImproverAgent());
		improvements().setAgentName(configuredImprover);
		// Whether this conversation is the one a <chat-dock/> frames. A dock stands down while its
		// conversation is shown outside of it in the window, and its own must not be what triggers
		// that.
		_dock = ChatDockScope.of(context);
		putState("insideDock", Boolean.valueOf(_dock != null));
		// What it offers the agent follows whether it is displayed and, in a dock, whether the dock
		// is open.
		addAttachListener(this::updateOffers);
		addDetachListener(this::updateOffers);
		addCleanupAction(this::withdrawOffers);
		if (_dock != null) {
			Runnable follow = this::updateOffers;
			_dock.addListener(follow);
			addCleanupAction(() -> _dock.removeListener(follow));
		}

		// Transcript. The trace level seeds the store's own axis (state key stays "traceMode"), which
		// the composer's trace picker then changes live.
		putState("traceMode", config.getTrace().getExternalName());
		putState("citations", Boolean.valueOf(config.getCitations()));
		String citationRenderer = config.getCitationRenderer();
		putState("citationRenderer", citationRenderer == null ? "" : citationRenderer.trim());
		Actions actions = config.getActions();
		putState("copy", Boolean.valueOf(actions.getCopy()));
		putState("rate", Boolean.valueOf(actions.getRate()));
		putState("regenerate", Boolean.valueOf(actions.getRegenerate()));
		putState("timestamp", Boolean.valueOf(actions.getTimestamp()));
		List<String> host = actions.getHost();
		putState("hostActions", host == null ? List.of() : List.copyOf(host));
		writeHeaderCommands(context, headerCommands);

		// Composer.
		putState("promptImprovementEnabled", Boolean.valueOf(configuredImprover != null));
		setupPlaceholder(context, config);
		putState("workingIndicator", ChatIcons.encode(context, config.getWorkingIndicator()));
		String referenceSource = blankToNull(config.getReferenceSource());
		putState("referenceSource", referenceSource == null ? "" : referenceSource);
		// A model-bound <mention> supplies the @ candidates declaratively and wins over the name above.
		Mention mention = config.getMention();
		if (mention != null) {
			setupMention(context, mention, functions);
		}
		// What this page states about the situation. Evaluated on the server, in the acting user's
		// context, whenever a message is sent in this chat. The user's own text is never touched by
		// any of this.
		// The selection first, because it is the one thing the user is most likely asking about, and
		// the block is read top down.
		setupSelection(context, config.getSelection(), functions.selectionLabel());
		setupContext(context, config.getContext());
		offerFacts();
		// The other direction: what this page offers the user to ask, evaluated the same way and for
		// the same reason - a card that names the open invoice has to be re-evaluated when another
		// one is opened.
		setupPrompts(context, config.getPrompts(), promptAccess);
		List<String> menuItems = config.getMenuItems();
		putState("menuItems", menuItems == null ? List.of() : List.copyOf(menuItems));
		Controls controls = config.getControls();
		putState("autoApprove", Boolean.valueOf(controls.getAutoApprove()));
		putState("enterHint", Boolean.valueOf(controls.getEnterHint()));
		putState("agentPicker", Boolean.valueOf(controls.getAgentPicker()));
		putState("modelPicker", Boolean.valueOf(controls.getModelPicker()));
		putState("thinking", Boolean.valueOf(controls.getThinking()));
		putState("mcp", Boolean.valueOf(controls.getMcp()));
		putState("attachments", Boolean.valueOf(controls.getAttachments()));
		putState("tracePicker", Boolean.valueOf(controls.getTracePicker()));

		// The open conversation is what the channel holds.
		ViewChannel input = input();
		_writable = functions.writable();
		_readOnly = TracedComputationObserver.bind(this, context, () -> isReadOnly(null), this::writeReadOnly);
		_title = TracedComputationObserver.bind(this, context, () -> titleOf(null),
			title -> putState(STATE_TITLE, title));
		writeNoneChosen();

		// The chats of the account, which the conversation's header and the App rail read their titles
		// from: written with every render, and again whenever they change (#596).
		_sessions = new SessionListWatch(TlAiExecutionFactory.getAgentSessionType(),
			ChatConversationControl::signedInPerson, ChatTranscripts::sessionList, this::putState);
		addAttachListener(() -> _sessions.attach(context.getModelScope()));
		addDetachListener(_sessions::detach);

		// What a conversation started here is about: offered to the chat while this control offers
		// the agent anything (offersToAgent), and read by the request that creates the conversation,
		// before its first message is sent.
		// What a conversation about it offers is what an empty chat offers, and follows the channel.
		// Without an object there, the first message creates one, if the element says how.
		ChannelRef subjectRef = config.getSubject();
		ViewChannel subjectChannel = subjectRef == null ? null : context.resolveChannel(subjectRef);
		_subjectChannel = subjectChannel;
		_subjectFactory = subjectFactory(config, functions.subjectFactory(), subjectChannel);
		if (_subjectFactory != null) {
			ChatSubjectFactory factory = _subjectFactory;
			offerToAgent(() -> offers().offerSubjectFactory(factory),
				() -> offers().withdrawSubjectFactory(factory));
		}
		if (subjectChannel != null) {
			ViewChannel subject = subjectChannel;
			offerToAgent(() -> offers().offerSubject(subject), () -> offers().withdrawSubject(subject));
			// Whether a new conversation may be begun is decided about the subject as well.
			ViewChannel.ChannelListener featuresListener = (sender, oldValue, newValue) -> {
				writeSubjectFeatures();
				observeReadOnly(shownSession());
			};
			subject.addListener(featuresListener);
			addCleanupAction(() -> subject.removeListener(featuresListener));
		}
		writeSubjectFeatures();
		// Decided for the conversation on the channel as soon as the subject is known, not only at
		// the first render.
		observeReadOnly(shownSession());
		observeTitle(shownSession());

		ChannelRef busyRef = config.getBusy();
		_busyChannel = busyRef == null ? null : context.resolveChannel(busyRef);

		_agentChannel = followTurnChannel(context, config.getAgent(), this::applyAgentFromChannel);
		_modelChannel = followTurnChannel(context, config.getModel(), this::applyModelFromChannel);
		_effortChannel = followTurnChannel(context, config.getEffort(), this::applyEffortFromChannel);
		_mcpChannel = followTurnChannel(context, config.getMcpServers(), this::applyServersFromChannel);

		allowPresenting(context, config.getPresent(), input);
		offerAgentCommands(context, config.getAgentCommands(), agentCommands);

		// The objects a host puts into the composer as reference tokens follow the same rule as the
		// turn settings: a *write* is what the composer follows. Read-only: a token the composer holds
		// is part of its unsent text, so nothing is ever written back and the channel is not kept.
		followTurnChannel(context, config.getReference(), this::applyReferenceFromChannel);
		// The same, for a passage of an object rather than the object: read-only for the same reason.
		followTurnChannel(context, config.getQuote(), this::applyQuoteFromChannel);
	}

	/**
	 * Opens the configured channels to an agent running in this window - the {@code present} tool's
	 * allow list - for as long as this control is displayed and, in a dock, the dock is open
	 * ({@link #offersToAgent()}).
	 *
	 * <p>
	 * Deny by default: what is not named here cannot be reached from a run. And only while displayed:
	 * the registration follows this control's attach and detach, so a page the user has left - a page
	 * of the shell they navigated away from, a classic tab that is not selected, the React page a
	 * browser tab showed before it showed the classic UI - offers no channel, and a run is neither
	 * offered the tool for it nor shows a table nobody sees there (#649). The channels are resolved
	 * here, in the view context, because that is the only place that has one - the agent thread knows a
	 * name and nothing else.
	 * </p>
	 *
	 * <p>
	 * A part of a conversation - a document the agent wrote in it - leaves these channels when
	 * another conversation is opened: it would go on standing beside a chat it does not belong to,
	 * and the selection of the page would state it to that chat's agent as the object the user has
	 * open.
	 * </p>
	 */
	private void allowPresenting(ViewContext context, List<ChannelRef> refs, ViewChannel input) {
		if (refs == null || refs.isEmpty()) {
			return;
		}
		List<ViewChannel> channels = new ArrayList<>();
		for (ChannelRef ref : refs) {
			if (ref == null) {
				continue;
			}
			String name = ref.getChannelName();
			ViewChannel channel = context.resolveChannel(ref);
			channels.add(channel);
			offerToAgent(() -> offers().allowPresenting(name, channel),
				() -> offers().denyPresenting(name, channel));
		}
		ViewChannel.ChannelListener leave = (sender, oldValue, newValue) -> {
			for (ViewChannel channel : channels) {
				if (isPartOfOtherSession(channel.get(), newValue)) {
					channel.set(null);
				}
			}
		};
		// The question about a form on such a part comes before the conversation changes.
		ViewChannel.VetoListener objections = new ViewChannel.VetoListener() {
			@Override
			public List<StateHandler> checkVeto(ViewChannel sender, Object oldValue, Object newValue) {
				return objections(channel -> isPartOfOtherSession(channel.get(), newValue));
			}

			@Override
			public List<StateHandler> checkDirty(ViewChannel sender) {
				return objections(channel -> isPartOfOtherSession(channel.get(), null));
			}

			private List<StateHandler> objections(Predicate<ViewChannel> emptied) {
				return channels.stream().filter(emptied).flatMap(channel -> channel.dirtyHandlers().stream()).toList();
			}
		};
		input.addListener(leave);
		input.addVetoListener(objections);
		addCleanupAction(() -> {
			input.removeListener(leave);
			input.removeVetoListener(objections);
		});
	}

	/**
	 * Whether the given value is a part of a conversation other than the given open one.
	 */
	static boolean isPartOfOtherSession(Object value, Object openSession) {
		if (!(value instanceof TLObject object) || !object.tValid()) {
			return false;
		}
		TLObject container = object.tContainer();
		return container instanceof AgentSession && container != openSession;
	}

	/**
	 * Offers the configured commands to an agent running in this window - the allow list of the page
	 * command tools - for as long as this control is displayed and, in a dock, the dock is open
	 * ({@link #offersToAgent()}).
	 *
	 * <p>
	 * Deny by default and only while displayed, for the reasons {@link #allowPresenting(ViewContext,
	 * List, ViewChannel)} gives. Each command is built here, in the view context, the way a button of the page
	 * builds it: its inputs are resolved and its rules bound here, and its chain runs here. The rules
	 * decide anew whenever the command is run, so the command needs no observation of its inputs.
	 * </p>
	 */
	private void offerAgentCommands(ViewContext context, List<AgentCommand> configs, List<ViewCommand> commands) {
		for (int n = 0; n < configs.size() && n < commands.size(); n++) {
			AgentCommand config = configs.get(n);
			ViewCommand command = commands.get(n);
			if (command == null) {
				continue;
			}
			PageCommand offered = new PageCommand(config.getName(), config.getDescription(),
				config.getDeclaredParameters(), ViewCommandModel.forCommand(context, command, config), context);
			offerToAgent(() -> offers().offerCommand(offered), () -> offers().withdrawCommand(offered));
		}
	}

	/**
	 * Resolves one turn-setting channel and makes the composer follow it.
	 *
	 * @param ref
	 *        The configured channel, or <code>null</code> when the element wires none.
	 * @param apply
	 *        What to do with a value written to it, now and on every later write.
	 * @return The resolved channel, or <code>null</code>.
	 */
	private ViewChannel followTurnChannel(ViewContext context, ChannelRef ref, Consumer<Object> apply) {
		if (ref == null) {
			return null;
		}
		ViewChannel channel = context.resolveChannel(ref);
		ViewChannel.ChannelListener listener = (sender, oldValue, newValue) -> apply.accept(newValue);
		channel.addListener(listener);
		addCleanupAction(() -> channel.removeListener(listener));
		apply.accept(channel.get());
		return channel;
	}

	/**
	 * Writes what is read for the acting account on every render: its chat list and what it may
	 * choose from in the composer - the agents, models and MCP servers
	 * ({@link #STATE_CAPABILITIES}).
	 */
	@Override
	protected void onBeforeWrite() {
		super.onBeforeWrite();
		_sessions.write();
		observeReadOnly(shownSession());
		observeTitle(shownSession());
		Person person = signedInPerson();
		putState(STATE_CAPABILITIES, person == null ? ChatCapabilitiesResponse.create()
			: ChatCapabilities.build(person, improvements().getAgentName()));
	}

	/**
	 * Writes {@link #STATE_SUBJECT_FEATURES} for the {@link #currentSubject() subject} of a new
	 * conversation.
	 */
	private void writeSubjectFeatures() {
		putState(STATE_SUBJECT_FEATURES, ChatTranscripts.featuresDto(subjectFeatures(currentSubject())));
	}

	private BackendFeatures subjectFeatures(TLObject subject) {
		TLStructuredType subjectType;
		if (subject != null) {
			subjectType = subject.tType();
		} else if (_subjectFactory != null) {
			// The first message creates a subject of this type.
			subjectType = _subjectFactory.type();
		} else {
			return ConversationBackendService.internalFeatures();
		}
		try {
			return ConversationBackendService.featuresFor(subjectType);
		} catch (RuntimeException ex) {
			// The send asks the resolvers again and fails there, where the user is told; showing the
			// chat must not break on it.
			Logger.warn("Could not ask what a conversation about a " + TLModelUtil.qualifiedName(subjectType)
				+ " offers.", ex, ChatConversationControl.class);
			return ConversationBackendService.internalFeatures();
		}
	}

	/**
	 * The {@link ChatSubjectFactory} of the given configuration, <code>null</code> for none.
	 *
	 * @param function
	 *        The instantiated {@link Config#getSubjectFactory()}, <code>null</code> for none.
	 * @param subject
	 *        The channel that shows the subject; <code>null</code> for none.
	 */
	private static ChatSubjectFactory subjectFactory(ChatConversationElement.Config config,
			ChatConversationElement.Config.SubjectFactory function, ViewChannel subject) {
		if (function == null) {
			return null;
		}
		String missingType = ChatConversationElement.missingSubjectType(config);
		if (missingType != null) {
			throw new ConfigurationError(missingType);
		}
		TLModelPartRef typeRef = config.getSubjectType();
		if (!(typeRef.resolveType() instanceof TLStructuredType type)) {
			throw new ConfigurationError("The '" + ChatConversationElement.Config.SUBJECT_TYPE + "' '"
				+ typeRef.qualifiedName() + "' of a <chat-conversation> is no class.");
		}
		return new ChatSubjectFactory(function, type, subject);
	}

	/**
	 * Follows the session the conversation shows from now on.
	 */
	@Override
	protected void conversationShown(TLObject session) {
		writeNoneChosen();
		observeReadOnly(session);
		observeTitle(session);
		writeSubjectFeatures();
	}

	/**
	 * Outside a dock, the observation says so, which makes a dock of the window that holds the same
	 * conversation stand down.
	 */
	@Override
	protected void configure(ConversationFrames frames) {
		if (_dock == null) {
			frames.shownOutsideDockIn(ReactWindowRegistry.windowSubSession(TLContextManager.getSubSession()));
		}
	}

	/** Writes {@link #STATE_NONE_CHOSEN}. */
	private void writeNoneChosen() {
		putState(STATE_NONE_CHOSEN, Boolean.valueOf(shownSession() == null));
	}

	/**
	 * Decides {@link #STATE_READ_ONLY} for the given session, the one the conversation shows, and
	 * follows the values the decision reads from now on.
	 *
	 * @param session
	 *        The session shown, see {@link #shownSession()}.
	 */
	private void observeReadOnly(TLObject session) {
		_readOnly.setComputation(() -> isReadOnly(session));
	}

	/** Writes {@link #STATE_TITLE} for the given session, and follows its title from now on. */
	private void observeTitle(TLObject session) {
		_title.setComputation(() -> titleOf(session));
	}

	/** The title of the given stored session; empty for a new conversation and for none. */
	private static String titleOf(TLObject session) {
		if (session == null || session.tTransient() || !session.tValid()) {
			return "";
		}
		return StringServices.nonNull(ChatHistoryService.getTitle(session));
	}

	/**
	 * Whether the acting account may not change the given session in this conversation.
	 *
	 * @param session
	 *        The session shown. A new conversation is read-only when it may not be
	 *        {@link #isWritable(TLObject, TLObject) begun} about its {@link #currentSubject()
	 *        subject}; <code>null</code> for none, which leaves nothing to write.
	 */
	private Boolean isReadOnly(TLObject session) {
		if (session == null) {
			return Boolean.TRUE;
		}
		if (session.tTransient()) {
			return Boolean.valueOf(!isWritable(session, currentSubject()));
		}
		return Boolean.valueOf(!mayWrite(currentPerson(), session));
	}

	/**
	 * What a new conversation begun now is about: the subject of the {@link #draft() draft}, else the
	 * object in the {@link #_subjectChannel subject channel}; <code>null</code> for none.
	 */
	private TLObject currentSubject() {
		TLObject ofDraft = subjectOf(draft());
		if (ofDraft != null) {
			return ofDraft;
		}
		return _subjectChannel == null ? null : singleObject(_subjectChannel.get());
	}

	@Override
	protected boolean mayBegin() {
		return draft() != null;
	}

	/**
	 * Writes the decided {@link #STATE_READ_ONLY}.
	 */
	private void writeReadOnly(Boolean readOnly) {
		putState(STATE_READ_ONLY, readOnly);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * If the writable script reads a value the user must not read ({@link ReadDenied}), the session
	 * is not writable.
	 * </p>
	 */
	@Override
	protected boolean isWritable(TLObject session, TLObject subject) {
		if (_writable == null) {
			return true;
		}
		return ReadDenied.orElse(() -> _writable.writable(session, subject), false);
	}

	/**
	 * The acting account, <code>null</code> for a visitor: the chat has no anonymous mode, and the
	 * chats stored against the anonymous account are no visitor's to see.
	 */
	private static Person signedInPerson() {
		return TLContext.isAnonymous() ? null : currentPerson();
	}

	@Override
	protected void onAttach() {
		super.onAttach();
		writeNoneChosen();
		reapply(_agentChannel, this::applyAgentFromChannel);
		reapply(_modelChannel, this::applyModelFromChannel);
		reapply(_effortChannel, this::applyEffortFromChannel);
		reapply(_mcpChannel, this::applyServersFromChannel);
	}

	private static void reapply(ViewChannel channel, Consumer<Object> apply) {
		if (channel != null) {
			apply.accept(channel.get());
		}
	}

	/**
	 * Writes whether the agent is working onto the busy channel.
	 *
	 * @param args
	 *        {@code busy} is {@code true} while a run is in flight.
	 */
	@ReactCommandHandler(value = "setBusy", params = {
		@ReactParam(name = "busy", type = "boolean", description = "True while the agent is working.")
	})
	public void setBusy(Map<String, Object> args) {
		if (_busyChannel == null) {
			return;
		}
		_busyChannel.set(Boolean.valueOf(truthy(args == null ? null : args.get("busy"))));
	}

	/**
	 * Reports what the composer is set to for the next turn, onto the four channels a host wired.
	 *
	 * <p>
	 * One command for all four because the composer settles them together: picking an agent also sets
	 * the model it is assigned and the servers it declares, and four commands would put a host
	 * through the intermediate states of one user action.
	 * </p>
	 *
	 * <p>
	 * They are taken together as well: where one channel refuses its value - for good, or to ask about
	 * unsaved input first -, the others get their values back, and the composer
	 * {@link #STATE_TURN_SETTINGS_WRITE goes back} to the settings in force. Once the user has saved or
	 * discarded the input, all of them are made and the composer shows them again.
	 * </p>
	 *
	 * @param args
	 *        {@code agent}, {@code model} and {@code effort} are names, empty for none;
	 *        {@code mcpServers} is the list of attached server names.
	 */
	@ReactCommandHandler(value = CMD_PUBLISH_TURN_SETTINGS, params = {
		@ReactParam(name = ARG_AGENT, type = "string", description = "Selected agent name, or empty."),
		@ReactParam(name = ARG_MODEL, type = "string", description = "Selected model name, or empty."),
		@ReactParam(name = ARG_EFFORT, type = "string", description = "Selected effort level, or empty."),
		@ReactParam(name = ARG_MCP_SERVERS, type = "string[]", description = "Attached MCP server names.")
	})
	public void publishTurnSettings(Map<String, Object> args) {
		if (_applyingFromChannel[0]) {
			return;
		}
		publish(new TurnSettings(stringArg(args, ARG_AGENT), stringArg(args, ARG_MODEL), stringArg(args, ARG_EFFORT),
			listArg(args, ARG_MCP_SERVERS)));
	}

	private void publish(TurnSettings settings) {
		TurnSettings former = _shown;
		_shown = settings;
		Deque<Runnable> undo = new ArrayDeque<>();
		try {
			// A value equal to what the channel holds notifies nobody, so the common case - the browser
			// re-reporting what a channel write just told it - stops here.
			setChannel(_agentChannel, settings.agent(), undo);
			setChannel(_modelChannel, settings.model(), undo);
			setChannel(_effortChannel, settings.effort(), undo);
			setChannel(_mcpChannel, settings.mcpServers(), undo);
		} catch (RuntimeException ex) {
			if (former != TurnSettings.NONE) {
				_shown = former;
			}
			while (!undo.isEmpty()) {
				try {
					undo.pop().run();
				} catch (RuntimeException problem) {
					ex.addSuppressed(problem);
				}
			}
			show(inForce());
			if (ex instanceof ChannelVetoException veto) {
				throw veto.withContinuation(() -> {
					publish(settings);
					show(settings);
				});
			}
			throw ex;
		}
	}

	/** What the channels say, and what the composer showed for a setting no channel says anything about. */
	private TurnSettings inForce() {
		String agent = nameOn(_agentChannel);
		String model = nameOn(_modelChannel);
		String effort = nameOn(_effortChannel);
		List<String> servers = _mcpChannel == null ? null : ChatTurnChannels.names(_mcpChannel.get());
		return new TurnSettings(
			agent != null ? agent : _shown.agent(),
			model != null ? model : _shown.model(),
			effort != null ? effort : _shown.effort(),
			servers != null ? servers : _shown.mcpServers());
	}

	private static String nameOn(ViewChannel channel) {
		return channel == null ? null : ChatTurnChannels.name(channel.get());
	}

	/** Lets the composer show the given settings, whatever it shows. */
	private void show(TurnSettings settings) {
		Map<String, Object> write = new LinkedHashMap<>();
		write.put(WRITE_SEQ, Integer.valueOf(++_settingsWrites));
		write.put(ARG_AGENT, StringServices.nonNull(settings.agent()));
		write.put(ARG_MODEL, StringServices.nonNull(settings.model()));
		write.put(ARG_EFFORT, StringServices.nonNull(settings.effort()));
		write.put(ARG_MCP_SERVERS, settings.mcpServers() == null ? List.of() : List.copyOf(settings.mcpServers()));
		putState(STATE_TURN_SETTINGS_WRITE, write);
	}

	/**
	 * Turns a model object written to the {@code reference} channel into one atomic reference token
	 * for the composer to insert at the caret.
	 *
	 * <p>
	 * The token is the same shape the {@code @} picker inserts, so it serialises to the same
	 * {@code <quote/>} on send. Anything that is not a model object clears the pending write.
	 * </p>
	 */
	private void applyReferenceFromChannel(Object value) {
		TLObject object = singleObject(value);
		if (object == null) {
			putState("referenceWrite", null);
			return;
		}
		Map<String, Object> fields = tokenOf(object);
		if (fields.isEmpty()) {
			putState("referenceWrite", null);
			return;
		}
		Map<String, Object> token = new LinkedHashMap<>(fields);
		token.put(WRITE_SEQ, Integer.valueOf(++_referenceWrites));
		applying(() -> putState("referenceWrite", token));
	}

	/**
	 * Turns a passage written to the {@code quote} channel into one atomic reference token for the
	 * composer to insert at the caret.
	 *
	 * <p>
	 * The sibling of {@link #applyReferenceFromChannel(Object)} for the case it cannot serve: the
	 * user marked a <em>piece</em> of an object in the host's own viewer, and only the host knows
	 * which. The token is the same shape either way, so it serialises to the same {@code <quote/>}
	 * on send - what differs is that its quoted text and its location come from the write rather
	 * than from the element's {@code <mention>} expressions. Anything that carries no passage clears
	 * the pending write; see {@link ChatQuotes#token}.
	 * </p>
	 */
	private void applyQuoteFromChannel(Object value) {
		Map<String, Object> token = ChatQuotes.token(value, this::objectToken);
		if (token == null) {
			putState("quoteWrite", null);
			return;
		}
		token.put(WRITE_SEQ, Integer.valueOf(++_quoteWrites));
		applying(() -> putState("quoteWrite", token));
	}

	private void applyAgentFromChannel(Object value) {
		String name = ChatTurnChannels.name(value);
		if (name == null) {
			putState(STATE_AGENT_SELECTED, null);
			return;
		}
		if (!ChatTurnChannels.allowsAgent(currentPerson(), name)) {
			refuse(_agentChannel, _shown.agent(), name, STATE_AGENT_SELECTED);
			return;
		}
		applying(() -> putState(STATE_AGENT_SELECTED, name));
	}

	private void applyModelFromChannel(Object value) {
		String name = ChatTurnChannels.name(value);
		if (name == null) {
			putState(STATE_MODEL_SELECTED, null);
			return;
		}
		if (!ChatTurnChannels.allowsModel(currentPerson(), currentAgent(), name)) {
			refuse(_modelChannel, _shown.model(), name, STATE_MODEL_SELECTED);
			return;
		}
		applying(() -> putState(STATE_MODEL_SELECTED, name));
	}

	/**
	 * How hard the model may think, which no role gates: what the providers accept is a property of
	 * the model, and the composer drops a level the selected one does not offer.
	 */
	private void applyEffortFromChannel(Object value) {
		String name = ChatTurnChannels.name(value);
		applying(() -> putState(STATE_EFFORT_SELECTED, name));
	}

	private void applyServersFromChannel(Object value) {
		List<String> names = ChatTurnChannels.names(value);
		if (names == null) {
			putState(STATE_MCP_SELECTED, null);
			return;
		}
		if (!ChatTurnChannels.allowsServers(currentPerson(), currentAgent(), names)) {
			refuse(_mcpChannel, _shown.mcpServers(), names, STATE_MCP_SELECTED);
			return;
		}
		applying(() -> putState(STATE_MCP_SELECTED, List.copyOf(names)));
	}

	/**
	 * Puts the composer's own setting back onto a channel that was written something forbidden.
	 *
	 * <p>
	 * The refusal itself is logged where it is decided. Writing back matters because the channel is
	 * two-way and a host reads it: left alone it would claim a setting the composer is not showing
	 * and the next send would be answered 403 for. Nothing to write back before the browser has
	 * reported anything, and the composer then simply does not follow.
	 * </p>
	 *
	 * <p>
	 * The composer's own setting may itself be one the account may not be given: an opened chat
	 * selects the agent and the model it last ran with, whatever became of them. The channel then
	 * states it, and nothing is there for the composer to follow; a value the state held before
	 * goes, so that writing that value again is a write the composer sees.
	 * </p>
	 *
	 * @param refused
	 *        The value that was written.
	 * @param stateKey
	 *        The state entry telling the composer what to follow.
	 */
	private void refuse(ViewChannel channel, Object composersOwn, Object refused, String stateKey) {
		if (refused.equals(composersOwn)) {
			putState(stateKey, null);
			return;
		}
		if (channel == null || composersOwn == null) {
			return;
		}
		applying(() -> channel.set(composersOwn));
	}

	/** The agent a model or a server write is judged against: the channel's, else the composer's. */
	private String currentAgent() {
		String wired = nameOn(_agentChannel);
		return wired != null ? wired : _shown.agent();
	}

	private void applying(Runnable action) {
		_applyingFromChannel[0] = true;
		try {
			action.run();
		} finally {
			_applyingFromChannel[0] = false;
		}
	}

	private static void setChannel(ViewChannel channel, Object value, Deque<Runnable> undo) {
		if (channel != null) {
			Object former = channel.get();
			channel.set(value);
			undo.push(() -> channel.set(former));
		}
	}

	/** A command argument as a name, or <code>null</code> when it is absent or blank. */
	private static String stringArg(Map<String, Object> args, String key) {
		Object value = args == null ? null : args.get(key);
		return value == null ? null : blankToNull(String.valueOf(value));
	}

	/** A command argument as a list of names; an empty list is an answer, a missing one is not. */
	private static List<String> listArg(Map<String, Object> args, String key) {
		Object value = args == null ? null : args.get(key);
		if (!(value instanceof Collection<?> many)) {
			return null;
		}
		List<String> names = new ArrayList<>(many.size());
		for (Object element : many) {
			String name = element == null ? null : blankToNull(String.valueOf(element));
			if (name != null) {
				names.add(name);
			}
		}
		return List.copyOf(names);
	}

	/**
	 * Compiles the {@code <selection/>} and makes it a per-turn fact.
	 *
	 * <p>
	 * Not {@link Context#getFacts() a fact} the host wrote, but the same thing once it reaches the
	 * model: one line of the {@code <turn-context>} block, read from the selection channel when a
	 * message is sent. What it says is {@link ChatSelection}'s to decide, so that every page states
	 * a selection the same way - label, type and the identifier the tools read back.
	 * </p>
	 */
	private void setupSelection(ViewContext context, Selection selection, LabelProvider naming) {
		if (selection == null) {
			return;
		}
		ViewChannel channel = context.resolveChannel(selection.getChannel());
		_facts.add(new SelectionSpec(selection.getName(), channel, naming));
	}

	/**
	 * Compiles the {@code <context>} facts.
	 *
	 * <p>
	 * A fact is evaluated when a message is sent, over the values its input channels hold then, so
	 * the run is told what the page is showing. The harness renders the stable ones into the environment block of
	 * the system prompt and the rest into the turn; it does not touch the message text.
	 * </p>
	 */
	private void setupContext(ViewContext context, Context facts) {
		if (facts == null || facts.getFacts().isEmpty()) {
			// A <context> that states no fact wires no input either: the inputs exist to be the
			// arguments of expressions there are none of.
			return;
		}
		for (Fact fact : facts.getFacts()) {
			// Compiled here, so that an expression that does not compile fails the page.
			QueryExecutor value = QueryExecutor.compile(fact.getValue());
			AgentFact compiled = new AgentFact(fact.getName(), fact.getStable(), value::execute);
			_facts.add(compiled::evaluate);
		}
		for (ChannelRef ref : facts.getInputs()) {
			_factInputs.add(context.resolveChannel(ref));
		}
	}

	/**
	 * Offers what this page states to the messages sent in its chat, for as long as this control is
	 * displayed and, in a dock, the dock is open ({@link #offersToAgent()}).
	 *
	 * <p>
	 * The facts are evaluated when a message is sent ({@link ChatWindowOffers#facts()}), so the run
	 * is told what the page shows at that moment.
	 * </p>
	 */
	private void offerFacts() {
		if (_facts.isEmpty()) {
			return;
		}
		Supplier<List<EnvironmentFact>> facts = this::currentFacts;
		offerToAgent(() -> offers().offerFacts(facts), () -> offers().withdrawFacts(facts));
	}

	/**
	 * Adds something this conversation offers the agent while {@link #offersToAgent()}.
	 *
	 * @param offer
	 *        Registers it on the {@link ChatWindowOffers}.
	 * @param withdraw
	 *        Undoes {@code offer}.
	 */
	private void offerToAgent(Runnable offer, Runnable withdraw) {
		_offers.add(new Runnable[] { offer, withdraw });
		if (_offering) {
			offer.run();
		}
	}

	/**
	 * Whether this conversation offers the agent what it offers: while it is displayed, and in a
	 * {@code <chat-dock>} only while that dock is open.
	 *
	 * <p>
	 * A closed dock keeps its content displayed - hidden, so that the browser store follows the
	 * conversation - but nobody sees it. One conversation has one set of
	 * registrations on its {@link ChatWindowOffers}, and the allow list of {@code present} is the
	 * union of the window's displayed channels, so a closed dock that offered its pane would take the
	 * tables of a page showing the same conversation, the last one attached winning.
	 * </p>
	 */
	private boolean offersToAgent() {
		return isAttached() && !isDisposed() && (_dock == null || _dock.isOpen());
	}

	private void updateOffers() {
		boolean offering = offersToAgent();
		if (offering == _offering) {
			return;
		}
		_offering = offering;
		for (Runnable[] entry : _offers) {
			entry[offering ? 0 : 1].run();
		}
	}

	private void withdrawOffers() {
		if (_offering) {
			_offering = false;
			for (Runnable[] entry : _offers) {
				entry[1].run();
			}
		}
	}

	/** Evaluates every fact as the page states it now, without the facts that have no value. */
	List<EnvironmentFact> currentFacts() {
		Object[] arguments = new Object[_factInputs.size()];
		for (int n = 0; n < arguments.length; n++) {
			arguments[n] = _factInputs.get(n).get();
		}
		List<EnvironmentFact> out = new ArrayList<>(_facts.size());
		for (ContextEntry entry : _facts) {
			EnvironmentFact fact = entry.evaluate(arguments);
			if (fact != null) {
				out.add(fact);
			}
		}
		return List.copyOf(out);
	}

	/**
	 * Compiles the {@code <prompts>} cards and keeps their texts current.
	 *
	 * <p>
	 * A card's text is evaluated here rather than on the click, for the same reason a
	 * {@code <fact>} is: the expression reads the page's channels, and the page is the server's to
	 * read. The browser then holds a finished sentence, so clicking a card costs no round trip -
	 * the composer is filled in the same tick as the caret moves.
	 * </p>
	 *
	 * <p>
	 * A card with an {@link Prompt#getAccessControl() access control} is decided at the same
	 * moments, for the acting user: the shared check is bound to this session's channels, and a
	 * check over an object follows its own input channels too.
	 * </p>
	 */
	private void setupPrompts(ViewContext context, Prompts prompts, List<UnitAccess> promptAccess) {
		if (prompts == null || prompts.getCards().isEmpty()) {
			// A <prompts> that offers no card wires no input either: the inputs exist to be the
			// arguments of expressions there are none of.
			return;
		}
		List<Prompt> cards = prompts.getCards();
		for (int n = 0; n < cards.size(); n++) {
			Prompt prompt = cards.get(n);
			UnitAccess access = n < promptAccess.size() ? promptAccess.get(n) : null;
			SecuredObject secured = access == null ? null : access.bind(context);
			if (access != null && access.isReactive()) {
				Registration observation = secured.observe(this::serializePrompts);
				addCleanupAction(observation::dispose);
			}
			_prompts.add(new PromptSpec(resolveText(prompt.getLabel()),
				ChatIcons.encode(context, prompt.getIcon()), QueryExecutor.compile(prompt.getValue()), access,
				secured));
		}
		for (ChannelRef ref : prompts.getInputs()) {
			ViewChannel channel = context.resolveChannel(ref);
			_promptInputs.add(channel);
			ViewChannel.ChannelListener listener = (sender, oldValue, newValue) -> serializePrompts();
			channel.addListener(listener);
			addCleanupAction(() -> channel.removeListener(listener));
		}
		serializePrompts();
		// A channel written while this control was detached notified nobody, the same reason the
		// facts and the mention candidates are read again on the way back.
		addAttachListener(this::serializePrompts);
	}

	/**
	 * Pushes the placeholder of the prompt field, and keeps it current when it is computed from the
	 * page - see {@link ChatConversationElement.Config#getPlaceholderBy()}.
	 *
	 * <p>
	 * If the computing script reads a value the user must not read ({@link ReadDenied}), the field
	 * shows the {@link MaskedValues#placeholder()}.
	 * </p>
	 */
	private void setupPlaceholder(ViewContext context, ChatConversationElement.Config config) {
		String fixed = resolveText(config.getPlaceholder());
		ChatConversationElement.PlaceholderBy by = config.getPlaceholderBy();
		if (by == null) {
			putState("placeholder", fixed);
			return;
		}
		QueryExecutor value = QueryExecutor.compile(by.getValue());
		List<ViewChannel> inputs = new ArrayList<>();
		Runnable publish = () -> {
			Object[] arguments = new Object[inputs.size()];
			for (int n = 0; n < arguments.length; n++) {
				arguments[n] = inputs.get(n).get();
			}
			String computed;
			try {
				computed =
					ReadDenied.orElseGet(() -> label(value.execute(arguments)), MaskedValues::placeholder);
			} catch (RuntimeException ex) {
				Logger.warn("Chat placeholder could not be evaluated: " + ex.getMessage(), ex,
					ChatConversationControl.class);
				computed = "";
			}
			putState("placeholder", computed.isBlank() ? fixed : computed);
		};
		for (ChannelRef ref : by.getInputs()) {
			ViewChannel channel = context.resolveChannel(ref);
			inputs.add(channel);
			ViewChannel.ChannelListener listener = (sender, oldValue, newValue) -> publish.run();
			channel.addListener(listener);
			addCleanupAction(() -> channel.removeListener(listener));
		}
		publish.run();
		// A channel written while this control was detached notified nobody, as for the cards.
		addAttachListener(publish);
	}

	/** Evaluates every card's text and pushes the set to the browser. */
	private void serializePrompts() {
		Object[] arguments = new Object[_promptInputs.size()];
		for (int n = 0; n < arguments.length; n++) {
			arguments[n] = _promptInputs.get(n).get();
		}
		List<Map<String, Object>> out = new ArrayList<>(_prompts.size());
		for (PromptSpec prompt : _prompts) {
			if (!prompt.isOffered()) {
				continue;
			}
			Map<String, Object> entry = new LinkedHashMap<>();
			entry.put(PROMPT_LABEL, prompt.label());
			entry.put(PROMPT_ICON, prompt.icon());
			entry.put(PROMPT_TEXT, prompt.evaluate(arguments));
			out.add(entry);
		}
		putState(STATE_PROMPTS, out);
	}

	/**
	 * One compiled {@code <prompt>}: its label and icon, which the configuration fixed, the
	 * expression that says what clicking it puts into the composer, and the access check that
	 * decides whether the acting user is offered it.
	 *
	 * <p>
	 * A card whose expression throws is pushed with an empty text and the browser leaves it out -
	 * the same trade the facts make. A mistyped expression costs the user one card; it does not
	 * cost them the page they were reading.
	 * </p>
	 *
	 * @param access
	 *        The shared access check of the card, {@code null} for a card offered to everybody.
	 * @param secured
	 *        The object the check is decided on, bound to this session; {@code null} without check.
	 */
	private record PromptSpec(String label, String icon, QueryExecutor value, UnitAccess access,
			SecuredObject secured) {

		/**
		 * Whether the acting user is offered this card now: the operation is allowed on the
		 * security root, or on the current object of the check.
		 */
		boolean isOffered() {
			if (!AccessChecks.isOffered(access)) {
				return false;
			}
			if (access == null) {
				return true;
			}
			try {
				return access.decide(secured) == Display.CONTENT;
			} catch (RuntimeException ex) {
				Logger.warn("Access to chat prompt card '" + label + "' could not be decided: " + ex.getMessage(),
					ex, ChatConversationControl.class);
				return false;
			}
		}

		/**
		 * The text as it stands now.
		 *
		 * @param arguments
		 *        The current values of the {@code <prompts>} inputs, in configured order.
		 */
		String evaluate(Object[] arguments) {
			try {
				// Qualified: the record's own `label` component would otherwise shadow the helper.
				return ChatConversationControl.label(value.execute(arguments));
			} catch (RuntimeException ex) {
				Logger.warn("Chat prompt card '" + label + "' could not be evaluated: " + ex.getMessage(),
					ex, ChatConversationControl.class);
				return "";
			}
		}
	}

	/**
	 * One line this page states about the situation, whoever wrote it.
	 *
	 * <p>
	 * Two kinds - a host's {@code <fact>} and the {@code <selection/>} - because they are one thing
	 * to everything downstream: a message sent in the chat is told both, and the harness sorts them
	 * into the system prompt or the turn by {@link EnvironmentFact#stable()} alone.
	 * </p>
	 */
	private interface ContextEntry {

		/**
		 * The fact as it stands now, or <code>null</code> when it has no value: a line without a
		 * value tells the model nothing.
		 *
		 * @param arguments
		 *        The current values of the {@code <context>} inputs, in configured order.
		 */
		EnvironmentFact evaluate(Object[] arguments);
	}

	/**
	 * The compiled {@code <selection/>}: what stands on the page's selection channel, right now.
	 *
	 * <p>
	 * It reads its own channel rather than an argument, because the channel is its own and not one
	 * of the {@code <context>} inputs - a page states a selection without writing a {@code <context>}
	 * at all.
	 * </p>
	 *
	 * <p>
	 * Never stable: what the user has selected is the value that changes most often in a
	 * conversation, and the environment block has to stay byte-identical across its turns.
	 * </p>
	 */
	private record SelectionSpec(String name, ViewChannel channel, LabelProvider naming)
			implements ContextEntry {

		@Override
		public EnvironmentFact evaluate(Object[] arguments) {
			String value;
			try {
				value = ChatSelection.describe(channel.get(),
					naming == null ? null : naming::getLabel);
			} catch (RuntimeException ex) {
				// The same rule as for a fact: no value, no line. And only the class of the exception
				// in the warning: its message can quote the data of the selected object.
				Logger.warn("The chat could not state the selection '" + name + "' ("
					+ ex.getClass().getName() + ").", ChatConversationControl.class);
				Logger.debug("The chat could not state the selection '" + name + "'.", ex,
					ChatConversationControl.class);
				return null;
			}
			return new EnvironmentFact(name, value, false);
		}
	}

	/**
	 * Compiles the {@code <mention>} expressions, pushes the initial candidate set and keeps it live.
	 *
	 * <p>
	 * The candidates are shaped exactly as the browser's {@code ReferenceCandidate}, so the composer's
	 * existing {@code @} picker consumes them unchanged. The filtering as the user types happens in the
	 * browser, so {@link Mention#getLimit()} bounds the payload.
	 * </p>
	 */
	private void setupMention(ViewContext context, Mention mention, ChatConversationElement.Functions functions) {
		_mentionRows = functions.mentionRows();
		_mentionLabel = functions.mentionLabel();
		_mentionText = functions.mentionText();
		_mentionLimit = Math.max(1, mention.getLimit());
		Set<TLStructuredType> observed = resolveObservedTypes(mention.getObservedTypes());

		List<Object> initial = new ArrayList<>(executeRows(_mentionRows));
		serializeCandidates(initial);

		RowSourceObserver<Object> observer = new RowSourceObserver<>(
			initial,
			args -> new ArrayList<>(executeRows(_mentionRows)),
			observed,
			List.of(),
			this::serializeCandidates);
		// Re-run on (re)attach as well: an object created while the user was on another view (the
		// observer detached) would otherwise be missed until a full reload.
		addAttachListener(() -> {
			observer.attach(context.getModelScope());
			serializeCandidates(executeRows(_mentionRows));
		});
		addDetachListener(observer::detach);
	}

	/** Serialises the mention candidates to browser state, capped at the configured limit. */
	private void serializeCandidates(Collection<?> rows) {
		List<Map<String, Object>> out = new ArrayList<>();
		int count = 0;
		for (Object row : rows) {
			if (count >= _mentionLimit) {
				break;
			}
			if (!(row instanceof TLObject object)) {
				continue;
			}
			Map<String, Object> token = tokenOf(object);
			if (token.isEmpty()) {
				continue;
			}

			Map<String, Object> candidate = new LinkedHashMap<>();
			candidate.put("id", token.get("id"));
			candidate.put("label", token.get("label"));
			candidate.put("token", token);
			out.add(candidate);
			count++;
		}
		putState("referenceCandidates", out);
	}

	private static Collection<?> executeRows(Mention.Rows rows) {
		return rows.rows();
	}

	private static Set<TLStructuredType> resolveObservedTypes(List<TLModelPartRef> refs) {
		if (refs == null || refs.isEmpty()) {
			return Set.of();
		}
		Set<TLStructuredType> types = new HashSet<>();
		for (TLModelPartRef ref : refs) {
			TLStructuredType type = (TLStructuredType) ref.resolveType();
			if (type == null) {
				throw new RuntimeException("Failed to resolve observed type: " + ref.qualifiedName());
			}
			types.add(type);
		}
		return types;
	}

	/**
	 * One object as the browser's reference token: what {@code @} inserts and what the
	 * {@code reference} channel writes.
	 *
	 * <p>
	 * A nested {@code <mention>} says how this application labels an object and what quoted text it
	 * puts into the message; without one the object's own label is both. Empty for an object with no
	 * stable id - there would be nothing for a host tool to resolve - and for an object the user may
	 * not {@link DiscoverRight#isMasked(Object) discover}, whose identity is not disclosed.
	 * </p>
	 */
	private Map<String, Object> tokenOf(TLObject object) {
		String id = idOf(object);
		if (id.isEmpty() || DiscoverRight.isMasked(object)) {
			return Map.of();
		}
		String label = _mentionLabel != null ? mentionText(_mentionLabel, object) : label(object);
		Map<String, Object> token = new LinkedHashMap<>();
		// The qualified type and the identifier the tools read (#616): with them the agent can answer
		// about a referenced object without a call, or read it with getInstance in one.
		token.put("kind", object.tType() == null ? "" : TLModelUtil.qualifiedName(object.tType()));
		token.put("id", id);
		token.put("label", label);
		token.put("text", _mentionText != null ? mentionText(_mentionText, object) : label);
		return token;
	}

	/**
	 * The label or quoted text of an object in a reference token.
	 *
	 * <p>
	 * If the script reads a value the user must not read ({@link ReadDenied}), the text is the
	 * {@link MaskedValues#placeholder()}.
	 * </p>
	 */
	private static String mentionText(LabelProvider script, TLObject object) {
		return ReadDenied.orElseGet(() -> script.getLabel(object), MaskedValues::placeholder);
	}

	/**
	 * The same for a value a channel handed over, which is a model object or nothing this element
	 * can make a token of.
	 */
	private Map<String, Object> objectToken(Object value) {
		return value instanceof TLObject object ? tokenOf(object) : Map.of();
	}

	/**
	 * The id a mention carries: the {@code TypeName:id} every tool reads back
	 * ({@link ReadFilter#idOf(TLObject)}), so a referenced object is one {@code getInstance} away;
	 * empty for a transient object, which has none.
	 */
	private static String idOf(TLObject object) {
		if (object == null || object.tTransient()) {
			return "";
		}
		String id = ReadFilter.idOf(object);
		return id == null ? "" : id;
	}

	/** A display label for an expression result (formats dates, objects and text uniformly). */
	private static String label(Object value) {
		return ColumnProviderService.label(value);
	}

	private static boolean truthy(Object value) {
		if (value instanceof Boolean flag) {
			return flag.booleanValue();
		}
		return value != null && Boolean.parseBoolean(String.valueOf(value));
	}

	/**
	 * Puts the {@link Config#getCommands() commands} as a toolbar into the head of the transcript.
	 */
	private void writeHeaderCommands(ViewContext context, HeaderCommands headerCommands) {
		if (headerCommands.commands().isEmpty()) {
			return;
		}
		List<ViewCommandModel> models =
			ViewCommands.buildCommandModels(context, headerCommands.commands(), headerCommands.configs());
		ViewCommands.registerLifecycle(context, models, this);
		ReactToolbarControl toolbar = ToolbarBuilder.buildLive(context, new CommandScope(models),
			List.of(CommandPlacement.TOOLBAR, CommandPlacement.BUTTON_BAR), CommandCliqueService.getInstance(),
			ButtonDisplayMode.ICON_ONLY);
		putState(HEADER_COMMANDS, toolbar);
	}
}
