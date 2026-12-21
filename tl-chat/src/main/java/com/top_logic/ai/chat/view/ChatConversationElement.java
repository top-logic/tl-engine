/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodHandles.Lookup;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.CommaSeparatedStrings;
import com.top_logic.basic.config.ConfigurationDescriptorConfig;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ExternallyNamed;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.Derived;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.ListBinding;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.NonNullable;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.Ref;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.config.constraint.impl.MandatoryIfSet;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ChannelRefFormat;
import com.top_logic.layout.view.channel.CommaSeparatedChannelRefs;
import com.top_logic.layout.view.command.GenericViewCommand;
import com.top_logic.layout.view.command.ViewCommand;
import com.top_logic.layout.view.security.AccessControl;
import com.top_logic.layout.view.security.DeniedUnitDisplay;
import com.top_logic.layout.view.security.UnitAccess;
import com.top_logic.layout.view.security.WithAccessControl;
import com.top_logic.model.TLObject;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.ai.core.agent.AgentRuntimeService.AllAgentNameOptions;
import com.top_logic.ai.core.tools.parameters.DeclaredParameters;

/**
 * Declarative {@code <chat-conversation/>} element: the transcript and the prompt field as one view
 * element.
 *
 * <p>
 * Merges what used to be the separate {@code <chat-thread/>} and {@code <chat-composer/>} elements.
 * Transcript and input almost always sit together, so they are one placeable box; a session list (a
 * {@code <data-list>} of {@code AgentSession}s) and a rail ({@code <side-rail>}) stay separate
 * because those genuinely want independent placement. Several chat elements on one page join the
 * same conversation through {@code chat-id}. The {@code input} channel carries the open
 * {@code AgentSession}; the optional {@code busy} channel is written {@code true} while the agent
 * works, so a host can disable its own commands.
 * </p>
 *
 * <p>
 * Four further channels carry what the user set up for the next turn: {@code agent}, {@code model},
 * {@code effort} and {@code mcp-servers}. Each is two-way - the composer writes the user's choice and
 * follows a write from outside - so a host can show which agent answers, gate a button on the model,
 * or pre-select an agent for a page. They carry the <em>names</em> these things are known by, because
 * a name is what every request, and the security policy behind it, is written in: only an agent
 * authored in the knowledge base is a model object at all, while the shipped agents, the models and
 * the MCP servers are configuration. See {@link ChatTurnChannels}.
 * </p>
 *
 * <p>
 * {@code present} is the other direction and the only one the <em>agent</em> drives: the channels
 * named there are the ones a run may write with the {@code present} tool, and nothing else on the
 * page is reachable from a run. <b>Deny by default</b> - an element that names none lets no agent
 * write any channel, and a run on a page that names none is not offered the tool at all. See
 * {@link Config#getPresent()} and {@link com.top_logic.ai.chat.tools.ChatPresentTool}.
 * </p>
 *
 * <p>
 * {@code <agent-commands>} is the agent's other way into the page, deny by default the same way:
 * the commands listed there - ordinary commands whose chain opens a dialog or shows a view - are the
 * ones a run may run, and only while this element is displayed. See {@link Config#getAgentCommands()}
 * and {@link com.top_logic.ai.chat.tools.ChatCommandTool}.
 * </p>
 *
 * <p>
 * Three more carry the composer's unsent text: {@code draft} is the text itself, two-way;
 * {@code reference} turns a written model object into one atomic reference token inside it; and
 * {@code quote} does the same for a passage <em>of</em> an object, which only the viewer that showed
 * it can name. Together they are what lets a button anywhere on the page put a question into the
 * chat without a line of code - an {@code <execute-script>} that builds the sentence or the passage
 * and a {@code <write-channel>} that writes it.
 * </p>
 */
public class ChatConversationElement implements UIElement {

	/**
	 * How much of the agent's execution the transcript shows.
	 *
	 * <p>
	 * One knob: it replaces the former separate trace-mode and run-summary. {@link #SUMMARY} is the
	 * collapsed-but-expandable run summary the user clicks to open.
	 * </p>
	 */
	public enum Trace implements ExternallyNamed {

		/** Only the answer; no execution detail. */
		NONE("none"),

		/** A collapsed one-line run summary the user can expand. */
		SUMMARY("summary"),

		/** The full execution trace, inline. */
		DETAILED("detailed");

		private final String _externalName;

		Trace(String externalName) {
			_externalName = externalName;
		}

		@Override
		public String getExternalName() {
			return _externalName;
		}
	}

	/** Configuration for {@link ChatConversationElement}. */
	@TagName("chat-conversation")
	public interface Config extends UIElement.Config {

		/**
		 * Configuration property name for {@link #getChatId()}.
		 *
		 * @see #getChatId()
		 */
		String CHAT_ID = "chat-id";

		/**
		 * Configuration property name for {@link #getInput()}.
		 *
		 * @see #getInput()
		 */
		String INPUT = "input";

		/**
		 * Configuration property name for {@link #getSubject()}.
		 *
		 * @see #getSubject()
		 */
		String SUBJECT = "subject";

		/**
		 * Configuration property name for {@link #getSubjectFactory()}.
		 *
		 * @see #getSubjectFactory()
		 */
		String SUBJECT_FACTORY = "subject-factory";

		/**
		 * Configuration property name for {@link #getSubjectType()}.
		 *
		 * @see #getSubjectType()
		 */
		String SUBJECT_TYPE = "subject-type";

		/**
		 * Configuration property name for {@link #getWritable()}.
		 *
		 * @see #getWritable()
		 */
		String WRITABLE = "writable";

		/**
		 * Configuration property name for {@link #getBusy()}.
		 *
		 * @see #getBusy()
		 */
		String BUSY = "busy";

		/**
		 * Configuration property name for {@link #getAgent()}.
		 *
		 * @see #getAgent()
		 */
		String AGENT = "agent";

		/**
		 * Configuration property name for {@link #getModel()}.
		 *
		 * @see #getModel()
		 */
		String MODEL = "model";

		/**
		 * Configuration property name for {@link #getEffort()}.
		 *
		 * @see #getEffort()
		 */
		String EFFORT = "effort";

		/**
		 * Configuration property name for {@link #getMcpServers()}.
		 *
		 * @see #getMcpServers()
		 */
		String MCP_SERVERS = "mcp-servers";

		/**
		 * Configuration property name for {@link #getPresent()}.
		 *
		 * @see #getPresent()
		 */
		String PRESENT = "present";

		/**
		 * Configuration property name for {@link #getAgentCommands()}.
		 *
		 * @see #getAgentCommands()
		 */
		String AGENT_COMMANDS = "agent-commands";

		/**
		 * Configuration property name for {@link #getDraft()}.
		 *
		 * @see #getDraft()
		 */
		String DRAFT = "draft";

		/**
		 * Configuration property name for {@link #getReference()}.
		 *
		 * @see #getReference()
		 */
		String REFERENCE = "reference";

		/**
		 * Configuration property name for {@link #getQuote()}.
		 *
		 * @see #getQuote()
		 */
		String QUOTE = "quote";

		/**
		 * Configuration property name for {@link #getTrace()}.
		 *
		 * @see #getTrace()
		 */
		String TRACE = "trace";

		/**
		 * Configuration property name for {@link #getCitations()}.
		 *
		 * @see #getCitations()
		 */
		String CITATIONS = "citations";

		/**
		 * Configuration property name for {@link #getCitationRenderer()}.
		 *
		 * @see #getCitationRenderer()
		 */
		String CITATION_RENDERER = "citation-renderer";

		/**
		 * Configuration property name for {@link #getActions()}.
		 *
		 * @see #getActions()
		 */
		String ACTIONS = "actions";

		/**
		 * Configuration property name for {@link #getPromptImproverAgent()}.
		 *
		 * @see #getPromptImproverAgent()
		 */
		String PROMPT_IMPROVER_AGENT = "prompt-improver-agent";

		/**
		 * Configuration property name for {@link #getPlaceholder()}.
		 *
		 * @see #getPlaceholder()
		 */
		String PLACEHOLDER = "placeholder";

		/**
		 * Configuration property name for {@link #getPlaceholderBy()}.
		 *
		 * @see #getPlaceholderBy()
		 */
		String PLACEHOLDER_BY = "placeholder-by";

		/**
		 * Configuration property name for {@link #getWorkingIndicator()}.
		 *
		 * @see #getWorkingIndicator()
		 */
		String WORKING_INDICATOR = "working-indicator";

		/**
		 * Configuration property name for {@link #getControls()}.
		 *
		 * @see #getControls()
		 */
		String CONTROLS = "controls";

		/**
		 * Configuration property name for {@link #getReferenceSource()}.
		 *
		 * @see #getReferenceSource()
		 */
		String REFERENCE_SOURCE = "reference-source";

		/**
		 * Configuration property name for {@link #getMention()}.
		 *
		 * @see #getMention()
		 */
		String MENTION = "mention";

		/**
		 * Configuration property name for {@link #getContext()}.
		 *
		 * @see #getContext()
		 */
		String CONTEXT = "context";

		/**
		 * Configuration property name for {@link #getSelection()}.
		 *
		 * @see #getSelection()
		 */
		String SELECTION = "selection";

		/**
		 * Configuration property name for {@link #getPrompts()}.
		 *
		 * @see #getPrompts()
		 */
		String PROMPTS = "prompts";

		/**
		 * Configuration property name for {@link #getMenuItems()}.
		 *
		 * @see #getMenuItems()
		 */
		String MENU_ITEMS = "menu-items";

		/**
		 * Configuration property name for {@link #getCommands()}.
		 *
		 * @see #getCommands()
		 */
		String COMMANDS = "commands";

		/**
		 * Configuration property name for {@link #getReactElement()}.
		 *
		 * @see #getReactElement()
		 */
		String REACT_ELEMENT = "react-element";

		/**
		 * The element implementation.
		 *
		 * Hidden in the layout editor: the tag already fixes it, and changing it gives an element
		 * that no longer matches the options shown beside it.
		 */
		@Override
		@Hidden
		@ClassDefault(ChatConversationElement.class)
		Class<? extends UIElement> getImplementationClass();

		/**
		 * Optional override for the auto-derived personalization key.
		 *
		 * Hidden in the layout editor: the key derived from the view context is the right one, and a
		 * hand-written value silently moves what a user has personalized somewhere else.
		 */
		@Override
		@Hidden
		String getPersonalizationKey();

		/**
		 * Which conversation this element shows, when it must not be the one the enclosing
		 * {@code <chat>} names.
		 *
		 * Leave it empty: an element inside a {@code <chat>} shows that chat, and an element outside
		 * every {@code <chat>} shows {@code default}, so the pieces of one page find each other
		 * without being told. Set it only to break out of the enclosing chat, e.g. for a second
		 * conversation beside the first.
		 */
		@Name(CHAT_ID)
		@Label("Chat id")
		@Nullable
		String getChatId();

		/**
		 * Channel holding the open {@code AgentSession}. The conversation shows the chat the channel
		 * holds and writes back the chat the first message stores or the user opens.
		 *
		 * <p>
		 * A new chat is a transient {@code AgentSession}, as {@code chatNew()} creates it: the first
		 * message stores it, and the channel then holds the stored chat. While the channel is empty,
		 * no chat is chosen and there is no input line. To let the user write at once when the page
		 * opens, initialize the channel with a new chat:
		 * </p>
		 *
		 * <pre>
		 * &lt;channel name="chatSession" init="chatNew()"/&gt;
		 * </pre>
		 *
		 * <p>
		 * The channel is the only selection: to open a chat, write it onto the channel. A command that
		 * starts a chat with {@code chatStart} writes the result there, e.g. with a
		 * {@code <write-channel>} after the script. A channel listener that refuses a chat the
		 * conversation writes back, and writes another one, wins.
		 * </p>
		 *
		 * <p>
		 * Name the same channel in the chat list of the page, if it has one.
		 * </p>
		 */
		@Name(INPUT)
		@Label("Input")
		@Format(ChannelRefFormat.class)
		@Mandatory
		ChannelRef getInput();

		/**
		 * Optional channel naming the object a conversation started here is about.
		 *
		 * <p>
		 * What stands on this channel when the user's first message creates the conversation is
		 * written onto that session as {@code tl.ai.execution:AgentSession#subject}, and stays
		 * there. A page that is about one object at a time - a project, an invoice, a contract -
		 * thereby gets one conversation per object without remembering anything itself:
		 * </p>
		 *
		 * <pre>
		 * &lt;chat-conversation input="chatSession" subject="project"/&gt;
		 * </pre>
		 *
		 * <p>
		 * Every run of the conversation is about that object: the agent reads it in the environment
		 * block of the run, as the line {@code - Subject:} with the identity of the object, if the
		 * user may read it. So a question such as "which tickets are still open here?" needs no
		 * further word about which project is meant.
		 * </p>
		 *
		 * <p>
		 * Only on the way out. Which conversation is shown stays the {@code input} channel's
		 * business, and which conversations a user may pick from stays the {@code <data-list>}'s -
		 * scoped by asking the object for the sessions that refer to it:
		 * </p>
		 *
		 * <pre>
		 * &lt;rows&gt;project -&gt; ifElse(isEmpty($project), list(),
		 *     $project.referers(`tl.ai.execution:AgentSession#subject`)
		 *         .filter(s -&gt; $s.get(`tl.ai.execution:AgentSession#owner`) == currentUser()))&lt;/rows&gt;
		 * </pre>
		 *
		 * <p>
		 * A conversation is stamped once, by the request that brings it into being - before its first
		 * message is sent, so that a {@link com.top_logic.ai.chat.backend.ConversationBackendResolver}
		 * deciding from the subject already answers that message. Opening an older one while
		 * another object stands here does not move it, and a conversation started while the channel
		 * was empty keeps no subject rather than being given one later - unless the
		 * {@link #getSubjectFactory() subject factory} creates one with its first message, which
		 * this channel then shows.
		 * </p>
		 */
		@Name(SUBJECT)
		@Label("Subject")
		@Format(ChannelRefFormat.class)
		@Nullable
		ChannelRef getSubject();

		/**
		 * Optional function creating the subject of a conversation with its first message, see
		 * {@link SubjectFactory}.
		 *
		 * <p>
		 * For an application in which every conversation has an object of its own that comes into
		 * being with the conversation. The function takes the text of the first message and the list
		 * of its attached files (as binary data) and returns the subject. As TL-Script:
		 * </p>
		 *
		 * <pre>
		 * &lt;chat-conversation input="chatSession" subject="task"
		 *     subject-type="my.module:Task"
		 *     subject-factory="text -&gt; attachments -&gt; {
		 *         task = new(`my.module:Task`);
		 *         $task.set(`my.module:Task#name`, $text);
		 *         $task;
		 *     }"/&gt;
		 * </pre>
		 *
		 * <p>
		 * It is called only by the first message of a conversation, which creates the conversation,
		 * and only while the {@link #getSubject() subject} channel holds no object; an object there is
		 * the subject as without a function. It runs after everything that may refuse the message
		 * without the conversation, in a transaction of its own and as the signed-in account. A
		 * {@link com.top_logic.util.error.TopLogicException} it throws refuses the message with its
		 * text and creates nothing; so does a result that is no object of the
		 * {@link #getSubjectType() subject type}. Afterwards, the conversation is created about the
		 * new object, and the subject channel shows it.
		 * </p>
		 */
		@Name(SUBJECT_FACTORY)
		@Label("Subject factory")
		@Nullable
		PolymorphicConfiguration<? extends SubjectFactory> getSubjectFactory();

		/**
		 * Creation of the subject of a conversation with its first message.
		 *
		 * @see Config#getSubjectFactory()
		 */
		interface SubjectFactory {

			/**
			 * Creates the subject of a conversation.
			 *
			 * <p>
			 * Runs in a transaction of its own, as the signed-in account.
			 * </p>
			 *
			 * @param text
			 *        The text of the first message.
			 * @param attachments
			 *        The files attached to the first message.
			 * @return The created subject, an object of the {@link Config#getSubjectType() subject
			 *         type}.
			 */
			Object create(String text, List<BinaryData> attachments);

		}

		/**
		 * The type of the objects the {@link #getSubjectFactory() subject factory} creates.
		 *
		 * <p>
		 * Required with a subject factory. An empty chat offers the controls of a conversation about
		 * an object of this type, as long as the {@link #getSubject() subject} channel holds no
		 * object.
		 * </p>
		 */
		@Name(SUBJECT_TYPE)
		@Label("Subject type")
		@Nullable
		@Constraint(value = MandatoryIfSet.class, args = @Ref(SUBJECT_FACTORY))
		TLModelPartRef getSubjectType();

		/**
		 * Optional function of a conversation and its subject deciding whether the conversation may
		 * be written in this element at all, see {@link Writable}.
		 *
		 * <p>
		 * Who may read or write an existing conversation is decided by the model-based security: Read
		 * on the session shows it, Write lets the account send into it and change it. This function
		 * narrows Write for reasons that are no question of rights, e.g. a conversation about an
		 * object that has been archived. For a new conversation, whose session is transient, it decides
		 * whether the account may begin one about its subject, else about the object in the
		 * {@link #getSubject() subject} channel. Here, a conversation about a closed project is read-only, and only the owner of a
		 * project begins one about it:
		 * </p>
		 *
		 * <pre>
		 * &lt;chat-conversation input="chatSession" subject="project"
		 *     writable="session -&gt; subject -&gt; $subject.get(`my.module:Project#closed`) != true
		 *         and (!$session.transient() or $subject.get(`my.module:Project#owner`) == currentUser())"/&gt;
		 * </pre>
		 *
		 * <p>
		 * The function gets the session, a transient one for a new conversation, and the subject: the
		 * {@code tl.ai.execution:AgentSession#subject} of an existing session, the object a new
		 * conversation would be about - empty when there is none, also while a
		 * {@link #getSubjectFactory() subject factory} would create it with the first message.
		 * </p>
		 *
		 * <p>
		 * An existing session may be written where the account has Write on it and the function
		 * answers {@code true}; a new conversation may be begun where the function answers
		 * {@code true}. Otherwise the conversation is shown read-only: without the input line and
		 * without the actions that change it, and the server refuses such commands - the first
		 * message of a new conversation with a reason, before its session is created. Empty: Write
		 * alone decides for an existing session, and everybody the page shows the chat may begin a
		 * new one.
		 * </p>
		 */
		@Name(WRITABLE)
		@Label("Writable")
		@Nullable
		PolymorphicConfiguration<? extends Writable> getWritable();

		/**
		 * Decision whether a conversation may be written in a {@code <chat-conversation>}.
		 *
		 * @see Config#getWritable()
		 */
		interface Writable {

			/**
			 * Whether the given conversation may be written here.
			 *
			 * @param session
			 *        The open {@code tl.ai.execution:AgentSession}, a
			 *        {@link TLObject#tTransient() transient} one for a new conversation.
			 * @param subject
			 *        The object the conversation is about: the subject of the session, for a new
			 *        conversation the object it would be created about; <code>null</code> for none.
			 * @return Whether the account may send into the conversation and change it - for an
			 *         existing session provided it has Write on it -, for a new conversation whether
			 *         it may begin it.
			 */
			boolean writable(TLObject session, TLObject subject);

		}

		/**
		 * Optional output channel written {@code true} while the agent is working.
		 */
		@Name(BUSY)
		@Label("Busy")
		@Format(ChannelRefFormat.class)
		@Nullable
		ChannelRef getBusy();

		/**
		 * Optional two-way channel holding the name of the agent the composer is set to.
		 *
		 * The composer writes what the user picked, and follows a write from outside. An empty
		 * channel says nothing and leaves the picker alone. A name this account may not run is
		 * ignored, and the composer's own agent is written back.
		 */
		@Name(AGENT)
		@Label("Agent")
		@Format(ChannelRefFormat.class)
		@Nullable
		ChannelRef getAgent();

		/**
		 * Optional two-way channel holding the name of the model the next turn runs on.
		 *
		 * Written and followed like {@link #getAgent()}. Picking an agent sets this to the model that
		 * agent is assigned, so a host sees the model a turn would really use.
		 */
		@Name(MODEL)
		@Label("Model")
		@Format(ChannelRefFormat.class)
		@Nullable
		ChannelRef getModel();

		/**
		 * Optional two-way channel holding how hard the model may be asked to think.
		 *
		 * One of the levels the selected model offers, empty for none. Written and followed like
		 * {@link #getAgent()}; a level the model does not know is dropped by the composer, as the
		 * thinking picker's own choice is.
		 */
		@Name(EFFORT)
		@Label("Effort")
		@Format(ChannelRefFormat.class)
		@Nullable
		ChannelRef getEffort();

		/**
		 * Optional two-way channel holding the names of the MCP servers attached to the next turn.
		 *
		 * A collection of names, or one name. Written and followed like {@link #getAgent()}; an empty
		 * channel says nothing, while an empty collection attaches no server at all.
		 */
		@Name(MCP_SERVERS)
		@Label("MCP servers")
		@Format(ChannelRefFormat.class)
		@Nullable
		ChannelRef getMcpServers();

		/**
		 * The channels this page lets the agent write, comma-separated - the allow list of the
		 * {@code present} tool.
		 *
		 * <p>
		 * <b>Deny by default.</b> Empty means the agent may write no channel of this page at all,
		 * and a {@code present} call naming any other channel is refused with a message saying
		 * which names exist. Naming a channel here is a decision about how much of the page the
		 * agent may drive, so it is stated on the element rather than derived from what happens to
		 * be wired somewhere on the view.
		 * </p>
		 *
		 * <p>
		 * The channels count while this element is displayed. A run whose page displays no element
		 * naming one is not offered the {@code present} tool at all, so the agent answers a request
		 * to see objects in text instead of with a call that is refused.
		 * </p>
		 *
		 * <p>
		 * The agent writes the objects, not the rendering: what the value looks like is whatever
		 * element reads that channel - a {@code <presentation-pane>}, a {@code <form>}, a
		 * {@code <data-list>}. Usually one channel, the one the pane reads:
		 * {@code present="paneObject"}.
		 * </p>
		 *
		 * <p>
		 * A run without a browser window - headless, TL-Script, the scheduler - has no channels at
		 * all whatever this says; the tool reports that and does nothing.
		 * </p>
		 */
		@Name(PRESENT)
		@Label("Present")
		@Format(CommaSeparatedChannelRefs.class)
		@Nullable
		List<ChannelRef> getPresent();

		/**
		 * The commands of this page an agent may run - the allow list of the
		 * {@link com.top_logic.ai.chat.tools.ChatCommandTool page command tools}.
		 *
		 * <p>
		 * <b>Deny by default.</b> Empty means an agent can run no command of this page, and a run
		 * whose page displays no element listing one is not offered the tools at all. Each entry is
		 * an ordinary command with a name and a description for the model: its action chain opens
		 * a dialog, shows a view, writes a channel - whatever a button of the page could do - and
		 * it runs the way a click on such a button runs it, after its executability rules and
		 * access checks have admitted it.
		 * </p>
		 *
		 * <pre>
		 * &lt;agent-commands&gt;
		 *   &lt;agent-command name="connectGit"
		 *     description="Opens the form in which the user enters the access token of a git connection."&gt;
		 *     &lt;open-dialog dialog-view="app/git-connection.view.xml"/&gt;
		 *   &lt;/agent-command&gt;
		 * &lt;/agent-commands&gt;
		 * </pre>
		 *
		 * <p>
		 * A command declaring {@link AgentCommand#getParameters() parameters} takes their values
		 * from the agent - a text, a number, one of a set of values, the id of an object the user
		 * may read - checked against the declaration; its chain and its rules see them as arguments
		 * of their names, for this run only.
		 * </p>
		 *
		 * <p>
		 * The commands count while this element is displayed. A run without a browser window -
		 * headless, TL-Script, the scheduler - can run none of them whatever this says.
		 * </p>
		 *
		 * <p>
		 * A command runs without the user being asked first: listing it here is the page's
		 * decision that an agent may trigger it. List commands whose effect the user completes in
		 * the page - a dialog the user fills in and saves, a view the user looks at - and not a
		 * chain that changes data by itself.
		 * </p>
		 *
		 * @see AgentCommand
		 */
		@Name(AGENT_COMMANDS)
		@Label("Agent commands")
		@Key(ViewCommand.Config.NAME)
		@EntryTag(AgentCommand.TAG_NAME)
		List<AgentCommand> getAgentCommands();

		/**
		 * Commands shown as buttons at the end of the head of the transcript.
		 *
		 * <p>
		 * Each is a standard view command - a {@code <generic-command>} with label, image, badge,
		 * executability and input. A page with a {@code <side-rail>} beside the conversation puts the
		 * button here that opens and closes the rail: it toggles the {@code open-channel} of the rail
		 * and shows the {@code badge-channel} of the rail as its badge.
		 * </p>
		 */
		@Name(COMMANDS)
		@Label("Commands")
		@EntryTag("command")
		@TreeProperty
		List<PolymorphicConfiguration<? extends ViewCommand>> getCommands();

		/**
		 * Optional two-way channel holding the text standing in the composer, unsent.
		 *
		 * <p>
		 * The composer reports what the user has typed - when they pause, when the field loses the
		 * focus, and just before a send - and follows a write from outside: the written text replaces
		 * the draft, the composer takes the focus and the caret goes to the end. The user still
		 * presses send, so a host that writes a question can be read before it goes.
		 * </p>
		 *
		 * <p>
		 * An empty write clears the draft; {@code null} says nothing and leaves the composer alone,
		 * which is what an unwritten channel holds.
		 * </p>
		 */
		@Name(DRAFT)
		@Label("Draft")
		@Format(ChannelRefFormat.class)
		@Nullable
		ChannelRef getDraft();

		/**
		 * Optional input channel: a model object written to it becomes one atomic reference token in
		 * the draft, exactly as picking it from the {@code @} menu would.
		 *
		 * <p>
		 * The token carries the object's label and its stable id, and the quoted text a nested
		 * {@code <mention>}'s {@code text} expression computes - without a {@code <mention>} the label
		 * is the quoted text as well, because the element has nothing else to say about the object.
		 * The token lands at the caret, so a host can write a sentence to {@link #getDraft() draft}
		 * and a reference into it.
		 * </p>
		 *
		 * <p>
		 * This channel is read, never written: the composer does not report its tokens back, because
		 * the draft they sit in is what {@link #getDraft() draft} already carries.
		 * </p>
		 */
		@Name(REFERENCE)
		@Label("Reference")
		@Format(ChannelRefFormat.class)
		@Nullable
		ChannelRef getReference();

		/**
		 * Optional input channel: a marked passage of an object becomes one atomic reference token
		 * in the draft, written as a map of what the token carries.
		 *
		 * <p>
		 * What {@link #getReference() reference} cannot say. That channel takes an object, whose
		 * quoted text is everything this element knows about it; a reader who marked one paragraph
		 * in the host's own viewer wants that paragraph quoted, and only the viewer that showed it
		 * knows which one. So this channel takes the token itself - the object the passage is from,
		 * the passage, and optionally a label, a location and a kind:
		 * </p>
		 *
		 * <pre>
		 * &lt;chat-conversation quote="chatQuote"/&gt;
		 * </pre>
		 *
		 * <p>
		 * A write is a map, which is what a TL-Script expression produces:
		 * </p>
		 *
		 * <pre>
		 * section -&gt; {"id": $section, "location": "02 Kontext", "text": $marked}
		 * </pre>
		 *
		 * <p>
		 * {@code id} is normally the model object itself rather than a printed identifier: the
		 * element then fills the kind, the stable id and the label from it - a nested
		 * {@code <mention>} having its say in the label - and the write only has to name the
		 * passage. A map with no {@code text} says nothing, because an object without a passage is
		 * what {@link #getReference() reference} is for. Like it, this channel is read and never
		 * written.
		 * </p>
		 */
		@Name(QUOTE)
		@Label("Quote")
		@Format(ChannelRefFormat.class)
		@Nullable
		ChannelRef getQuote();

		/**
		 * How much of the agent's execution the transcript shows: nothing, a collapsed summary, or
		 * the full inline trace. The user can still change it live with the composer's trace picker.
		 */
		@Name(TRACE)
		@Label("Trace")
		@FormattedDefault("summary")
		Trace getTrace();

		/**
		 * Whether the answer shows its cited sources at all: the inline markers and the per-answer
		 * "sources" pill. Off removes the whole citation surface from the transcript.
		 */
		@Name(CITATIONS)
		@Label("Citations")
		@BooleanDefault(true)
		boolean getCitations();

		/**
		 * Registered citation-renderer name (names a component set up in code). Empty keeps the
		 * built-in citation popover.
		 *
		 * Hidden in the layout editor: the value must match a registration in {@code TypeScript}.
		 */
		@Name(CITATION_RENDERER)
		@Label("Citation renderer")
		@Hidden
		@Nullable
		String getCitationRenderer();

		/**
		 * Which commands sit under a finished answer.
		 */
		@Name(ACTIONS)
		@Label("Actions")
		@ItemDefault
		Actions getActions();

		/**
		 * Name of the agent that improves draft prompts. Leave empty to disable prompt improvement.
		 */
		@Name(PROMPT_IMPROVER_AGENT)
		@Label("Prompt improver agent")
		@Options(fun = AllAgentNameOptions.class)
		@Nullable
		String getPromptImproverAgent();

		/**
		 * The invitation standing in the empty prompt field, in this application's own words.
		 *
		 * <p>
		 * Written here as a text per language, or as the key of one. Empty keeps the chat's own
		 * wording, which is what every application got before this option existed.
		 * </p>
		 *
		 * <p>
		 * It is the <em>idle</em> invitation only. While the agent is working the field keeps saying
		 * "type your next message", because that sentence is about the run rather than about this
		 * application, and an application that replaced it would be telling the user to start
		 * something that is already under way.
		 * </p>
		 */
		@Name(PLACEHOLDER)
		@Label("Placeholder")
		@Nullable
		ResKey getPlaceholder();

		/**
		 * The invitation standing in the empty prompt field, computed from the page.
		 *
		 * <p>
		 * For a chat whose subject the page decides: one chat element on every page of an
		 * application asks about the open project while there is one, and about everything else
		 * while there is none. A fixed {@link #getPlaceholder() placeholder} then names a scope the
		 * conversation does not have. The text follows its inputs. When it is empty, the
		 * {@link #getPlaceholder() placeholder} applies.
		 * </p>
		 */
		@Name(PLACEHOLDER_BY)
		@Label("Placeholder by")
		@Nullable
		PlaceholderBy getPlaceholderBy();

		/**
		 * What stands where the answer will appear while the agent works and has not written
		 * anything yet, in this application's own look - e.g. its logo, animated.
		 *
		 * <p>
		 * Empty keeps the chat's three pulsing dots. Otherwise one of three forms, sized to the
		 * height of the first text line (the {@code --chat-working-indicator-size} token):
		 * </p>
		 *
		 * <ul>
		 * <li>An SVG file, e.g. {@code /images/app-working.svg}. It is placed into the page itself
		 * rather than shown as a picture, so it can draw in {@code currentColor} or in the theme's
		 * colours ({@code var(--text-secondary)}) and then fits the light and the dark theme
		 * alike. The style sheet inside it therefore applies to the whole page: give its classes a
		 * prefix of the application's.</li>
		 * <li>An icon class, e.g. {@code css:app-working}, which the application's stylesheet
		 * draws and animates - the form for an image that differs per theme, because that
		 * stylesheet can choose it by {@code [data-theme]}.</li>
		 * <li>Any other image, e.g. an animated {@code .webp}, shown as it is.</li>
		 * </ul>
		 *
		 * <p>
		 * Whoever asked the system for less motion sees the SVG and the icon class standing still:
		 * the chat stops their CSS animations and pauses an SVG's own ones. An animated raster
		 * image cannot be stopped from outside, which is the reason to prefer the other two.
		 * </p>
		 *
		 * <p>
		 * Decorative, like the dots: what the screen reader announces while the agent works is the
		 * chat's own status text, whatever is configured here.
		 * </p>
		 */
		@Name(WORKING_INDICATOR)
		@Label("Working indicator")
		@Nullable
		ThemeImage getWorkingIndicator();

		/**
		 * Which pickers and footer controls the composer shows.
		 */
		@Name(CONTROLS)
		@Label("Controls")
		@ItemDefault
		Controls getControls();

		/**
		 * Registered reference-source name (names a component set up in code). Empty, and with no
		 * {@link #getMention() mention} binding, hides the {@code @} picker. A {@code mention} binding
		 * takes precedence over this name.
		 *
		 * Hidden in the layout editor: the value must match a registration in {@code TypeScript}; a
		 * designer binds {@code @} with the {@link #getMention() mention} group instead.
		 */
		@Name(REFERENCE_SOURCE)
		@Label("Reference source")
		@Hidden
		@Nullable
		String getReferenceSource();

		/**
		 * Declarative {@code @}-mention binding: lets {@code @} offer any model object, configured with
		 * TL-Script like {@code <data-list>}. When set, it supplies the {@code @} candidates and takes
		 * precedence over {@link #getReferenceSource()}.
		 */
		@Name(MENTION)
		@Label("Mention")
		@Nullable
		Mention getMention();

		/**
		 * What this page tells the agent about the situation the user is asking in.
		 *
		 * <p>
		 * The facts are computed from this page's channels and travel with every message the user
		 * sends, where the harness renders the stable ones into the environment block of the system
		 * prompt. The user's own message text is never touched - what the transcript shows is what the
		 * user wrote.
		 * </p>
		 */
		@Name(CONTEXT)
		@Label("Context")
		@Nullable
		Context getContext();

		/**
		 * The object the user has selected, stated to the agent in one line.
		 *
		 * <p>
		 * The question this answers is the one every user asks first - "what about the one I have
		 * open?" - and the shorthand for the {@code <fact>} nobody writes, because writing it means
		 * knowing how this product spells an object identifier. Name the page's selection channel
		 * and the conversation states the selected object, with its type and that identifier, as a
		 * per-turn fact of the {@code <turn-context>} block:
		 * </p>
		 *
		 * <pre>
		 * &lt;chat-conversation input="chatSession"&gt;
		 *   &lt;selection channel="selectedInvoice"/&gt;
		 * &lt;/chat-conversation&gt;
		 * </pre>
		 *
		 * <p>
		 * Never stable: what the user has selected is the thing that changes most often in a
		 * conversation, so it travels in the turn and never in the system prompt.
		 * </p>
		 *
		 * <p>
		 * A {@code <chat-dock/>} states it the same way, on the {@code <chat-conversation/>} nested
		 * inside it - and should, because the dock is where a user asks about the page behind it.
		 * The dock's own channel has to be handed the page's selection for that: a
		 * {@code <feed-window-channel>} in each page, and {@code <window-channels>} in the shell.
		 * </p>
		 */
		@Name(SELECTION)
		@Label("Selection")
		@Nullable
		Selection getSelection();

		/**
		 * The first questions this page offers, as cards the user clicks instead of typing.
		 *
		 * <p>
		 * A click fills the composer; it does not send. The user reads the sentence and presses
		 * send - the same rule {@link #getDraft() draft}, {@link #getReference() reference} and
		 * {@link #getQuote() quote} follow, and the reason a card may put a long, precise question
		 * there that nobody would type.
		 * </p>
		 *
		 * @see Prompts
		 */
		@Name(PROMPTS)
		@Label("Prompts")
		@Nullable
		Prompts getPrompts();

		/**
		 * Registered composer-menu-item names.
		 *
		 * Hidden in the layout editor: the values must match registrations in {@code TypeScript}.
		 */
		@Name(MENU_ITEMS)
		@Label("Menu items")
		@Hidden
		@Format(CommaSeparatedStrings.class)
		List<String> getMenuItems();

		/**
		 * Registered React element that renders this conversation.
		 *
		 * Defaults to {@code TLChatConversation}. Hidden in the layout editor: the value must match a
		 * registration in {@code TypeScript}.
		 */
		@Name(REACT_ELEMENT)
		@Label("React element")
		@Hidden
		@StringDefault("TLChatConversation")
		String getReactElement();
	}

	/**
	 * A command of the page an agent may run, see {@link Config#getAgentCommands()}.
	 *
	 * <p>
	 * An ordinary {@code <generic-command>}: its actions are its chain, and its
	 * {@link #getInputs() inputs}, {@link #getExecutability() executability} and
	 * {@link #getAccess() access} decide whether it can run, exactly as for a button. What it adds is
	 * the {@link #getDescription() description} the model chooses it by, and a
	 * {@link #getName() name} it must have, since that is what the model names it with.
	 * </p>
	 */
	@TagName(AgentCommand.TAG_NAME)
	public interface AgentCommand extends GenericViewCommand.Config {

		/** Access to the default methods of this interface for the configuration proxy. */
		Lookup LOOKUP = MethodHandles.lookup();

		/** The tag of an {@link AgentCommand} in {@link Config#getAgentCommands()}. */
		String TAG_NAME = "agent-command";

		/**
		 * Configuration property name for {@link #getDescription()}.
		 *
		 * @see #getDescription()
		 */
		String DESCRIPTION = "description";

		/**
		 * The name the model runs this command by.
		 *
		 * <p>
		 * Unique among the agent commands of the element.
		 * </p>
		 */
		@Override
		@Mandatory
		String getName();

		/**
		 * What the command does, told to the model to choose it by.
		 *
		 * <p>
		 * Read by the model, so it is English and not a resource, like every other text a tool puts
		 * in front of one. Say what the user sees afterwards and what the command is for - "Opens
		 * the form in which the user enters the access token of a git connection." - so that the
		 * model runs it when that is what the user needs, and tells the user what to do next.
		 * </p>
		 */
		@Name(DESCRIPTION)
		@Label("Description")
		@Mandatory
		@NonNullable
		String getDescription();

		/**
		 * Configuration property name for {@link #getParameters()}.
		 *
		 * @see #getParameters()
		 */
		String PARAMETERS = "parameters";

		/**
		 * Configuration property name for {@link #getDeclaredParameters()}.
		 *
		 * @see #getDeclaredParameters()
		 */
		String DECLARED_PARAMETERS = "declared-parameters";

		/**
		 * The values the agent passes when running the command.
		 *
		 * <p>
		 * Declared in the form of the {@code <properties>} of a layout template: per parameter its
		 * name and type, a label whose tooltip describes the parameter to the model, whether it is
		 * mandatory, its default, its allowed values ({@code <options>} or an enumeration type)
		 * and its constraints. The model receives them as JSON schema and passes their values as
		 * JSON object; values that do not fit the declaration are refused and the command does not
		 * run.
		 * </p>
		 *
		 * <p>
		 * The chain of the command, its executability rules and access checks, and its label,
		 * tooltip and image expressions see each parameter as argument of its name, e.g.
		 * {@code $tab}. A parameter holding a model object has the type
		 * {@code com.top_logic.model.TLObject}, the format
		 * {@code com.top_logic.ai.core.tools.model.AgentObjectFormat} and the model type in
		 * {@code <object-type>}: the agent passes the id of the object, which is read with the
		 * rights of the user. A click on a button of the same command has no values for the
		 * parameters; there, they are {@code null}.
		 * </p>
		 *
		 * <pre>
		 * &lt;parameters&gt;
		 *   &lt;property name="tab" type="String"&gt;
		 *     &lt;label&gt;
		 *       &lt;en&gt;Tab&lt;/en&gt;
		 *       &lt;tooltip&gt;&lt;en&gt;The tab to open.&lt;/en&gt;&lt;/tooltip&gt;
		 *     &lt;/label&gt;
		 *     &lt;mandatory/&gt;
		 *   &lt;/property&gt;
		 * &lt;/parameters&gt;
		 * </pre>
		 */
		@Name(PARAMETERS)
		@Label("Parameters")
		ConfigurationDescriptorConfig getParameters();

		/**
		 * The {@link #getParameters() parameters}, built once from their declaration.
		 */
		@Name(DECLARED_PARAMETERS)
		@Derived(fun = DeclaredParameters.FromDeclaration.class, args = @Ref(PARAMETERS))
		@Hidden
		DeclaredParameters getDeclaredParameters();

		/**
		 * The names of the {@link #getParameters() parameters}.
		 */
		@Override
		default List<String> parameterNames() {
			return getDeclaredParameters().names();
		}
	}

	/**
	 * The copy / rate / regenerate row, plus named host actions.
	 */
	@TagName("actions")
	public interface Actions extends ConfigurationItem {

		/**
		 * Configuration property name for {@link #getCopy()}.
		 *
		 * @see #getCopy()
		 */
		String COPY = "copy";

		/**
		 * Configuration property name for {@link #getRate()}.
		 *
		 * @see #getRate()
		 */
		String RATE = "rate";

		/**
		 * Configuration property name for {@link #getRegenerate()}.
		 *
		 * @see #getRegenerate()
		 */
		String REGENERATE = "regenerate";

		/**
		 * Configuration property name for {@link #getTimestamp()}.
		 *
		 * @see #getTimestamp()
		 */
		String TIMESTAMP = "timestamp";

		/**
		 * Configuration property name for {@link #getHost()}.
		 *
		 * @see #getHost()
		 */
		String HOST = "host";

		/**
		 * Whether a finished answer can be copied.
		 */
		@Name(COPY)
		@Label("Copy")
		@BooleanDefault(true)
		boolean getCopy();

		/**
		 * Whether a finished answer can be rated.
		 */
		@Name(RATE)
		@Label("Rate")
		@BooleanDefault(true)
		boolean getRate();

		/**
		 * Whether the last answer can be produced again.
		 */
		@Name(REGENERATE)
		@Label("Regenerate")
		@BooleanDefault(true)
		boolean getRegenerate();

		/**
		 * Whether the answer shows its timestamp.
		 */
		@Name(TIMESTAMP)
		@Label("Timestamp")
		@BooleanDefault(true)
		boolean getTimestamp();

		/**
		 * Registered message-action names (names components set up in code). Unknown names are ignored
		 * with a debug line; they do not fail the view.
		 *
		 * Hidden in the layout editor: the values must match registrations in {@code TypeScript}.
		 */
		@Name(HOST)
		@Label("Host")
		@Hidden
		@Format(CommaSeparatedStrings.class)
		List<String> getHost();
	}

	/**
	 * The pickers and footer switches on the composer.
	 */
	@TagName("controls")
	public interface Controls extends ConfigurationItem {

		/**
		 * Configuration property name for {@link #getAutoApprove()}.
		 *
		 * @see #getAutoApprove()
		 */
		String AUTO_APPROVE = "auto-approve";

		/**
		 * Configuration property name for {@link #getEnterHint()}.
		 *
		 * @see #getEnterHint()
		 */
		String ENTER_HINT = "enter-hint";

		/**
		 * Configuration property name for {@link #getAgentPicker()}.
		 *
		 * @see #getAgentPicker()
		 */
		String AGENT_PICKER = "agent-picker";

		/**
		 * Configuration property name for {@link #getModelPicker()}.
		 *
		 * @see #getModelPicker()
		 */
		String MODEL_PICKER = "model-picker";

		/**
		 * Configuration property name for {@link #getThinking()}.
		 *
		 * @see #getThinking()
		 */
		String THINKING = "thinking";

		/**
		 * Configuration property name for {@link #getMcp()}.
		 *
		 * @see #getMcp()
		 */
		String MCP = "mcp";

		/**
		 * Configuration property name for {@link #getAttachments()}.
		 *
		 * @see #getAttachments()
		 */
		String ATTACHMENTS = "attachments";

		/**
		 * Configuration property name for {@link #getTracePicker()}.
		 *
		 * @see #getTracePicker()
		 */
		String TRACE_PICKER = "trace-picker";

		/**
		 * Whether the auto-approve switch is shown.
		 */
		@Name(AUTO_APPROVE)
		@Label("Auto approve")
		@BooleanDefault(true)
		boolean getAutoApprove();

		/**
		 * Whether the footer shows the Enter hint.
		 */
		@Name(ENTER_HINT)
		@Label("Enter hint")
		@BooleanDefault(true)
		boolean getEnterHint();

		/**
		 * Whether the agent picker is offered.
		 */
		@Name(AGENT_PICKER)
		@Label("Agent picker")
		@BooleanDefault(true)
		boolean getAgentPicker();

		/**
		 * Whether the model picker is offered.
		 */
		@Name(MODEL_PICKER)
		@Label("Model picker")
		@BooleanDefault(true)
		boolean getModelPicker();

		/**
		 * Whether effort levels are offered.
		 */
		@Name(THINKING)
		@Label("Thinking")
		@BooleanDefault(true)
		boolean getThinking();

		/**
		 * Whether MCP servers can be toggled.
		 */
		@Name(MCP)
		@Label("MCP")
		@BooleanDefault(true)
		boolean getMcp();

		/**
		 * Whether files can be attached.
		 */
		@Name(ATTACHMENTS)
		@Label("Attachments")
		@BooleanDefault(true)
		boolean getAttachments();

		/**
		 * Whether the trace-mode picker is offered.
		 */
		@Name(TRACE_PICKER)
		@Label("Trace picker")
		@BooleanDefault(true)
		boolean getTracePicker();
	}

	/**
	 * What a page tells the agent about the situation the user is asking in.
	 *
	 * <p>
	 * Bound with TL-Script the way {@code <data-list>} binds its rows: the {@link #getInputs() inputs}
	 * are channels of this page whose current values become the leading arguments of every fact's
	 * {@link Fact#getValue() value} expression. The expressions are evaluated on the server, in the
	 * acting user's context, and re-evaluated whenever an input changes - so what travels with a
	 * message is what the page was showing when it was sent.
	 * </p>
	 *
	 * <p>
	 * Facts that the application states once and that hold for the whole conversation are
	 * {@link Fact#getStable() stable} and are rendered into the system prompt. A fact that changes
	 * while the conversation runs must not be: the environment block sits in front of every request
	 * of that conversation and has to stay byte-identical, or the provider's prompt cache misses on
	 * every turn. Such a fact is rendered into the per-turn {@code <turn-context>} block instead,
	 * which travels in the turn itself, beside the user's text.
	 * </p>
	 */
	@TagName("context")
	public interface Context extends ConfigurationItem {

		/**
		 * Configuration property name for {@link #getInputs()}.
		 *
		 * @see #getInputs()
		 */
		String INPUTS = "inputs";

		/**
		 * Configuration property name for {@link #getFacts()}.
		 *
		 * @see #getFacts()
		 */
		String FACTS = "facts";

		/**
		 * References to channels whose values become the leading positional arguments of every fact
		 * expression, in the order they are listed.
		 */
		@Name(INPUTS)
		@ListBinding(format = ChannelRefFormat.class, tag = "input", attribute = "channel")
		List<ChannelRef> getInputs();

		/**
		 * The facts themselves, in the order they reach the model.
		 *
		 * <p>
		 * The default container, so a fact is written as a direct child of the context rather than
		 * inside a wrapper element of its own.
		 * </p>
		 */
		@Name(FACTS)
		@DefaultContainer
		@EntryTag("fact")
		List<Fact> getFacts();
	}

	/**
	 * One fact a page states about the situation.
	 *
	 * @see Context
	 */
	@TagName("fact")
	public interface Fact extends ConfigurationItem {

		/**
		 * Configuration property name for {@link #getName()}.
		 *
		 * @see #getName()
		 */
		String NAME = "name";

		/**
		 * Configuration property name for {@link #getValue()}.
		 *
		 * @see #getValue()
		 */
		String VALUE = "value";

		/**
		 * Configuration property name for {@link #getStable()}.
		 *
		 * @see #getStable()
		 */
		String STABLE = "stable";

		/**
		 * What the fact is called in front of the model, e.g. {@code Project}.
		 */
		@Name(NAME)
		@Label("Name")
		@Mandatory
		String getName();

		/**
		 * TL-Script computing the value, taking the enclosing {@link Context#getInputs() inputs} as its
		 * leading arguments.
		 */
		@Name(VALUE)
		@Label("Value")
		@Mandatory
		@NonNullable
		Expr getValue();

		/**
		 * Whether the value holds for the whole conversation.
		 *
		 * <p>
		 * Only a stable fact reaches the system prompt. Leave it on for something the page decides
		 * once - the project a chat belongs to - and switch it off for something that follows the
		 * user's clicks.
		 * </p>
		 */
		@Name(STABLE)
		@Label("Stable")
		@BooleanDefault(true)
		boolean getStable();
	}

	/**
	 * The first questions this page offers, as cards standing under the greeting of a new chat.
	 *
	 * <p>
	 * A new chat is the one screen where a user has nothing to react to, and a page knows better
	 * than the chat what is worth asking on it. So a host names the questions here and the user
	 * clicks one instead of typing it.
	 * </p>
	 *
	 * <p>
	 * The cards stand between the greeting and the prompt field, and only there: a conversation the
	 * user opened from the list is not short of a first question, whether or not it holds a turn.
	 * That is the rule, not a default - there is nothing to switch off.
	 * </p>
	 *
	 * <p>
	 * Bound with TL-Script the way {@link Context} binds its facts: the {@link #getInputs() inputs}
	 * are channels of this page whose current values become the leading arguments of every card's
	 * {@link Prompt#getValue() value} expression, evaluated on the server in the acting user's
	 * context and re-evaluated whenever an input changes. A card can therefore name what the page is
	 * showing - "summarise <em>this</em> invoice" - rather than only a fixed sentence.
	 * </p>
	 *
	 * <p>
	 * Clicking one writes the evaluated text into the composer, exactly as a host writing the
	 * {@link Config#getDraft() draft} channel does, and the composer reports it back onto that
	 * channel. Nothing is sent.
	 * </p>
	 */
	@TagName("prompts")
	public interface Prompts extends ConfigurationItem {

		/**
		 * Configuration property name for {@link #getInputs()}.
		 *
		 * @see #getInputs()
		 */
		String INPUTS = "inputs";

		/**
		 * Configuration property name for {@link #getCards()}.
		 *
		 * @see #getCards()
		 */
		String CARDS = "cards";

		/**
		 * References to channels whose values become the leading positional arguments of every card
		 * expression, in the order they are listed.
		 */
		@Name(INPUTS)
		@ListBinding(format = ChannelRefFormat.class, tag = "input", attribute = "channel")
		List<ChannelRef> getInputs();

		/**
		 * The cards themselves, in the order they are shown.
		 *
		 * <p>
		 * The default container, so a card is written as a direct child of the section rather than
		 * inside a wrapper element of its own.
		 * </p>
		 */
		@Name(CARDS)
		@DefaultContainer
		@EntryTag("prompt")
		List<Prompt> getCards();
	}

	/**
	 * The placeholder of the prompt field as a TL-Script over the page's channels.
	 *
	 * @see Config#getPlaceholderBy()
	 */
	public interface PlaceholderBy extends ConfigurationItem {

		/**
		 * Configuration property name for {@link #getInputs()}.
		 *
		 * @see #getInputs()
		 */
		String INPUTS = "inputs";

		/**
		 * Configuration property name for {@link #getValue()}.
		 *
		 * @see #getValue()
		 */
		String VALUE = "value";

		/**
		 * References to channels whose values become the positional arguments of the
		 * {@link #getValue() value}, in the order they are listed.
		 */
		@Name(INPUTS)
		@ListBinding(format = ChannelRefFormat.class, tag = "input", attribute = "channel")
		List<ChannelRef> getInputs();

		/**
		 * TL-Script computing the text, in the user's language, e.g. with
		 * {@code #("..."@en, "..."@de)}. An empty result leaves the fixed placeholder in force.
		 */
		@Name(VALUE)
		@Label("Value")
		@Mandatory
		@NonNullable
		Expr getValue();
	}

	/**
	 * One question this page offers the user.
	 *
	 * @see Prompts
	 */
	@TagName("prompt")
	public interface Prompt extends WithAccessControl {

		/**
		 * Configuration property name for {@link #getLabel()}.
		 *
		 * @see #getLabel()
		 */
		String LABEL = "label";

		/**
		 * Configuration property name for {@link #getIcon()}.
		 *
		 * @see #getIcon()
		 */
		String ICON = "icon";

		/**
		 * Configuration property name for {@link #getValue()}.
		 *
		 * @see #getValue()
		 */
		String VALUE = "value";

		/**
		 * What the card says, in the user's own language.
		 *
		 * <p>
		 * The short form of the question, not the question itself: the card has one line, while the
		 * {@link #getValue() value} it fills in may be a paragraph.
		 * </p>
		 */
		@Name(LABEL)
		@Label("Label")
		@Mandatory
		ResKey getLabel();

		/**
		 * The icon on the card, e.g. {@code css:bi bi-receipt}.
		 *
		 * <p>
		 * Named the way a {@code <side-rail>} section names its icon. Cards without one show their
		 * label alone, which is what a set of cards that say nothing an icon could add should do.
		 * </p>
		 */
		@Name(ICON)
		@Label("Icon")
		@Nullable
		ThemeImage getIcon();

		/**
		 * TL-Script computing the text the click puts into the composer, taking the enclosing
		 * {@link Prompts#getInputs() inputs} as its leading arguments.
		 */
		@Name(VALUE)
		@Label("Value")
		@Mandatory
		@NonNullable
		Expr getValue();

		/**
		 * The operation the user needs for this card to be offered.
		 *
		 * <p>
		 * The same {@code <access-control>} a navigation item or a tile declares, decided for the
		 * acting user whenever the cards are computed: a card whose answer the user may not read is
		 * left out instead of leading to a "no access" answer. Without an
		 * {@link AccessControl#getObject() object}, the operation is checked on the security root;
		 * with one, on the object it computes from its own {@link AccessControl#getInputs() inputs},
		 * and the card follows these channels. A card is left out while the operation is refused or
		 * there is no object to check; it has no placeholder, so
		 * {@link DeniedUnitDisplay#PLACEHOLDER} is a configuration error.
		 * </p>
		 *
		 * @return {@code null} for a card offered to everybody.
		 */
		@Override
		@Name(ACCESS_CONTROL)
		@Label("Access control")
		@Nullable
		AccessControl getAccessControl();
	}

	/**
	 * The page's current selection, stated to the agent as one per-turn fact.
	 *
	 * <p>
	 * The one-line form of what {@link Fact} can express the long way round. The value it produces
	 * names the selected object three times over - the label the user sees, the qualified type name
	 * and the identifier every tool reads back - so the agent can both answer "which one do I have
	 * open?" and act on it. See {@link ChatSelection} for the exact form.
	 * </p>
	 *
	 * <p>
	 * It is a fact of the {@code <turn-context>} block and never of the system prompt: a selection is
	 * the value that changes most often in a conversation, and the environment block has to stay
	 * byte-identical across its turns or every provider's prompt cache misses.
	 * </p>
	 *
	 * @see Config#getSelection()
	 */
	@TagName("selection")
	public interface Selection extends ConfigurationItem {

		/**
		 * Configuration property name for {@link #getChannel()}.
		 *
		 * @see #getChannel()
		 */
		String CHANNEL = "channel";

		/**
		 * Configuration property name for {@link #getName()}.
		 *
		 * @see #getName()
		 */
		String NAME = "name";

		/**
		 * Configuration property name for {@link #getLabel()}.
		 *
		 * @see #getLabel()
		 */
		String LABEL = "label";

		/**
		 * The channel holding what the user has selected - one object, several, or nothing.
		 *
		 * <p>
		 * Normally the {@code selection} channel of the table or list the user picks in. A channel
		 * of <em>this</em> view: a page of a shell hands its selection to a dock in the shell's
		 * footer with a {@code <feed-window-channel>}, into a channel that
		 * {@code <window-channels>} publishes.
		 * </p>
		 */
		@Name(CHANNEL)
		@Label("Channel")
		@Mandatory
		@Format(ChannelRefFormat.class)
		ChannelRef getChannel();

		/**
		 * What the fact is called in front of the model.
		 *
		 * <p>
		 * Read by the model, so it is English and not a resource, like every other text a tool puts
		 * in front of one. Name what the page holds - {@code "Open invoice"}, {@code "Selected
		 * task"} - where that says more than the default does.
		 * </p>
		 */
		@Name(NAME)
		@Label("Name")
		@StringDefault(ChatSelection.DEFAULT_NAME)
		@NonNullable
		String getName();

		/**
		 * Computation of what to call one selected object, taking that object as its argument, e.g.
		 * the TL-Script {@code e -> $e.get(`my.module:Named#name`)}.
		 *
		 * <p>
		 * Left empty the application's own label is used - which is what the user sees on the
		 * screen, and therefore the right answer to a question about it. Configure an expression
		 * here when an object's label is not what makes it recognisable in a sentence.
		 * </p>
		 */
		@Name(LABEL)
		@Label("Label")
		@Nullable
		PolymorphicConfiguration<? extends LabelProvider> getLabel();
	}

	/**
	 * Declarative binding that lets {@code @} mention any model object.
	 *
	 * <p>
	 * Bound with TL-Script the same way {@code <data-list>} is: {@link #getRows() rows} computes the
	 * objects {@code @} may offer; {@link #getLabel() label} and {@link #getText() text} compute what is
	 * shown and what quoted text the mention puts into the message. Each mention carries the object's
	 * id as the agent's tools read it, so the agent can read the object with {@code getInstance}. Candidates are
	 * pushed to the browser and filtered there as the user types, so keep the set modest via
	 * {@link #getRows() rows} and {@link #getLimit() limit}.
	 * </p>
	 */
	@TagName("mention")
	public interface Mention extends ConfigurationItem {

		/**
		 * Configuration property name for {@link #getRows()}.
		 *
		 * @see #getRows()
		 */
		String ROWS = "rows";

		/**
		 * Configuration property name for {@link #getLabel()}.
		 *
		 * @see #getLabel()
		 */
		String LABEL = "label";

		/**
		 * Configuration property name for {@link #getText()}.
		 *
		 * @see #getText()
		 */
		String TEXT = "text";

		/**
		 * Configuration property name for {@link #getObservedTypes()}.
		 *
		 * @see #getObservedTypes()
		 */
		String OBSERVED_TYPES = "observed-types";

		/**
		 * Configuration property name for {@link #getLimit()}.
		 *
		 * @see #getLimit()
		 */
		String LIMIT = "limit";

		/**
		 * Computation of the objects {@code @} may mention, the way {@code <data-list>} and
		 * {@code <table>} bind {@code rows}; as TL-Script an expression without arguments, see
		 * {@link Rows}.
		 */
		@Name(ROWS)
		@Mandatory
		@NonNullable
		PolymorphicConfiguration<? extends Rows> getRows();

		/**
		 * The objects {@code @} may mention.
		 *
		 * @see Mention#getRows()
		 */
		interface Rows {

			/**
			 * Computes the objects {@code @} may offer.
			 *
			 * @return The candidates; values that are no objects are skipped.
			 */
			Collection<?> rows();

		}

		/**
		 * Optional computation of the shown label of one object and the mention's label, e.g. the
		 * TL-Script {@code o -> $o.label()}. Empty uses the object's own label.
		 */
		@Name(LABEL)
		@Label("Label")
		@Nullable
		PolymorphicConfiguration<? extends LabelProvider> getLabel();

		/**
		 * Optional computation of the quoted text the mention of one object puts into the message -
		 * what the agent reads. Empty uses the label.
		 */
		@Name(TEXT)
		@Label("Text")
		@Nullable
		PolymorphicConfiguration<? extends LabelProvider> getText();

		/**
		 * Types whose object changes (create / update / delete) re-run {@link #getRows()}, so the
		 * candidate set refreshes automatically.
		 */
		@Name(OBSERVED_TYPES)
		@Format(TLModelPartRef.CommaSeparatedTLModelPartRefs.class)
		List<TLModelPartRef> getObservedTypes();

		/**
		 * Most candidates pushed to the browser. The list is filtered in the browser as the user types,
		 * so this bounds the payload rather than the search.
		 */
		@Name(LIMIT)
		@Label("Limit")
		@IntDefault(50)
		int getLimit();
	}

	/**
	 * The functions of a {@link Config}, instantiated once for every control of the element.
	 *
	 * @param writable
	 *        {@link Config#getWritable()}, <code>null</code> for none.
	 * @param subjectFactory
	 *        {@link Config#getSubjectFactory()}, <code>null</code> for none.
	 * @param selectionLabel
	 *        {@link Selection#getLabel()}, <code>null</code> for none.
	 * @param mentionRows
	 *        {@link Mention#getRows()}, <code>null</code> without a {@link Config#getMention()
	 *        mention}.
	 * @param mentionLabel
	 *        {@link Mention#getLabel()}, <code>null</code> for none.
	 * @param mentionText
	 *        {@link Mention#getText()}, <code>null</code> for none.
	 */
	public record Functions(Config.Writable writable, Config.SubjectFactory subjectFactory,
			LabelProvider selectionLabel, Mention.Rows mentionRows, LabelProvider mentionLabel,
			LabelProvider mentionText) {

		/**
		 * Instantiates the functions of the given configuration.
		 */
		public static Functions instantiate(InstantiationContext context, Config config) {
			Selection selection = config.getSelection();
			Mention mention = config.getMention();
			return new Functions(
				context.getInstance(config.getWritable()),
				context.getInstance(config.getSubjectFactory()),
				selection == null ? null : context.getInstance(selection.getLabel()),
				mention == null ? null : context.getInstance(mention.getRows()),
				mention == null ? null : context.getInstance(mention.getLabel()),
				mention == null ? null : context.getInstance(mention.getText()));
		}
	}

	private final Config _config;

	private final List<ViewCommand> _agentCommands;

	private final HeaderCommands _commands;

	private final List<UnitAccess> _promptAccess;

	private final Functions _functions;

	/** Creates a {@link ChatConversationElement}. */
	@CalledByReflection
	public ChatConversationElement(InstantiationContext context, Config config) {
		_config = config;
		_agentCommands = instantiateAgentCommands(context, config);
		_commands = HeaderCommands.instantiate(context, config);
		_promptAccess = promptAccess(context, config);
		_functions = Functions.instantiate(context, config);
		String missingType = missingSubjectType(config);
		if (missingType != null) {
			context.error(missingType);
		}
	}

	/**
	 * Why the given configuration lacks the {@link Config#getSubjectType() subject type} its
	 * {@link Config#getSubjectFactory() subject factory} requires, <code>null</code> when it does
	 * not.
	 */
	static String missingSubjectType(Config config) {
		if (config.getSubjectFactory() == null || config.getSubjectType() != null) {
			return null;
		}
		return "A <chat-conversation> with '" + Config.SUBJECT_FACTORY + "' needs a '" + Config.SUBJECT_TYPE + "'.";
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		return new ChatConversationControl(context, _config, _agentCommands, _commands, _promptAccess,
			_functions);
	}

	/**
	 * The access checks of the {@link Config#getPrompts() cards}, in their order.
	 *
	 * <p>
	 * The checks are shared by every session displaying the element; what they decide is asked for
	 * the acting user each time the cards are computed.
	 * </p>
	 *
	 * @param context
	 *        The context reporting a check that cannot be created.
	 * @return One entry per card, {@code null} for a card without {@link Prompt#getAccessControl()
	 *         access control}.
	 */
	static List<UnitAccess> promptAccess(InstantiationContext context, Config config) {
		Prompts prompts = config.getPrompts();
		if (prompts == null) {
			return List.of();
		}
		List<UnitAccess> result = new ArrayList<>();
		for (Prompt prompt : prompts.getCards()) {
			AccessControl access = prompt.getAccessControl();
			if (access != null && access.getDenied() == DeniedUnitDisplay.PLACEHOLDER) {
				context.error("The '" + WithAccessControl.ACCESS_CONTROL + "' of a chat prompt card declares '"
					+ AccessControl.DENIED + "=\"" + DeniedUnitDisplay.PLACEHOLDER.getExternalName()
					+ "\"', but a card has no placeholder: it is left out while its operation is refused.");
			}
			result.add(UnitAccess.create(context, access));
		}
		return Collections.unmodifiableList(result);
	}

	/**
	 * The instantiated {@link Config#getCommands() commands} with their configurations, in their
	 * order.
	 *
	 * @param commands
	 *        The commands.
	 * @param configs
	 *        Their configurations.
	 */
	record HeaderCommands(List<ViewCommand> commands, List<ViewCommand.Config> configs) {

		/**
		 * Instantiates the {@link Config#getCommands() commands} of the given configuration.
		 *
		 * @param context
		 *        The context to instantiate the commands in; reports a command that cannot be
		 *        created.
		 */
		static HeaderCommands instantiate(InstantiationContext context, Config config) {
			List<ViewCommand> commands = new ArrayList<>();
			List<ViewCommand.Config> configs = new ArrayList<>();
			for (PolymorphicConfiguration<? extends ViewCommand> commandConfig : config.getCommands()) {
				ViewCommand command = context.getInstance(commandConfig);
				if (command != null && commandConfig instanceof ViewCommand.Config viewConfig) {
					commands.add(command);
					configs.add(viewConfig);
				}
			}
			return new HeaderCommands(commands, configs);
		}
	}

	/**
	 * The commands of {@link Config#getAgentCommands()}, in their order.
	 *
	 * @param context
	 *        The context to instantiate the commands in; reports a command that cannot be created.
	 */
	static List<ViewCommand> instantiateAgentCommands(InstantiationContext context, Config config) {
		List<ViewCommand> commands = new ArrayList<>();
		for (AgentCommand command : config.getAgentCommands()) {
			commands.add(context.getInstance(command));
		}
		return commands;
	}

	/**
	 * Drops names that have no registered renderer, with a debug line each, instead of failing the
	 * view.
	 *
	 * <p>
	 * The registered set is the names {@code registerMessageAction} has published. Names still
	 * travel to the browser in the control state so the registry can pick them up; this method is
	 * what the tests pin.
	 * </p>
	 */
	public static int ignoreUnknownHostActions(List<String> names, List<String> registered) {
		if (names == null || names.isEmpty()) {
			return 0;
		}
		int ignored = 0;
		List<String> known = registered == null ? List.of() : registered;
		for (String name : names) {
			if (name == null || name.isBlank()) {
				continue;
			}
			String trimmed = name.trim();
			if (known.contains(trimmed)) {
				continue;
			}
			Logger.debug("Ignoring unknown chat message action '" + trimmed + "'.", ChatConversationElement.class);
			ignored++;
		}
		return ignored;
	}
}
