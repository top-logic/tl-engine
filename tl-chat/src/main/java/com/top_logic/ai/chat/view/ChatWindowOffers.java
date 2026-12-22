/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import com.top_logic.ai.core.agent.environment.EnvironmentFact;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.col.TypedAnnotatable;
import com.top_logic.basic.col.TypedAnnotatable.Property;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.model.TLObject;

/**
 * What one chat control of a window offers to the agent runs of that window and to its own sends:
 * the channels an agent may write, the commands of the page it may run, the subject of a
 * conversation created there and what the page states about the situation.
 *
 * <p>
 * Each chat control has its own, which counts while the control is displayed: the control
 * {@link #register(TypedAnnotatable, ChatWindowOffers) registers} it with its window when it is
 * attached and {@link #unregister(TypedAnnotatable, ChatWindowOffers) takes it back} when it is
 * detached or disposed. A send reads the subject and the facts of the control it is sent through;
 * an agent run reads the channels and commands of every displayed chat control of its window and of
 * its account.
 * </p>
 *
 * <p>
 * <b>Offers serve the account they were made for.</b> A login in a window keeps the window's
 * sub-session and changes its person, and the window's tree is built anew for the new person, with
 * offers of their own; a run of the person before reaches none of them.
 * </p>
 */
public final class ChatWindowOffers {

	@SuppressWarnings("unchecked")
	private static final Property<Set<ChatWindowOffers>> OFFERS =
		TypedAnnotatable.propertySet("tl.chat.view.offers");

	/**
	 * The person these offers serve, <code>null</code> for a window nobody is signed in to.
	 */
	private final Person _account;

	/**
	 * The channels the control lets an agent write, by name.
	 *
	 * <p>
	 * Deny by default: a channel is in here only because a {@code <chat-conversation present="…">}
	 * named it. Concurrent because a running agent reads it from its own thread while the window
	 * renders.
	 * </p>
	 */
	private final Map<String, ViewChannel> _presentable = new ConcurrentHashMap<>();

	/**
	 * The commands of the page an agent may run, by name.
	 *
	 * <p>
	 * Deny by default, as {@link #_presentable}: a command is in here only because a
	 * {@code <chat-conversation>} lists it among its {@code <agent-commands>}.
	 * </p>
	 */
	private final Map<String, PageCommand> _commands = new ConcurrentHashMap<>();

	/**
	 * The channel holding what a conversation created through the control is about, {@code null}
	 * while it names none.
	 *
	 * @see #offerSubject(ViewChannel)
	 */
	private volatile ViewChannel _subject;

	/**
	 * Creates the subject of a conversation created through the control while {@link #_subject}
	 * holds no object, {@code null} for none.
	 *
	 * @see #offerSubjectFactory(ChatSubjectFactory)
	 */
	private volatile ChatSubjectFactory _subjectFactory;

	/**
	 * What the control's {@code <chat-conversation>} states about the situation, {@code null} while
	 * it states nothing.
	 *
	 * @see #offerFacts(Supplier)
	 */
	private volatile Supplier<List<EnvironmentFact>> _facts;

	/**
	 * Creates {@link ChatWindowOffers}.
	 *
	 * @param account
	 *        The person the offers serve, <code>null</code> for a window nobody is signed in to.
	 */
	public ChatWindowOffers(Person account) {
		_account = account;
	}

	/** The person these offers serve, <code>null</code> for a window nobody is signed in to. */
	public Person account() {
		return _account;
	}

	/**
	 * Makes the given offers count for the agent runs of {@code scope}'s window.
	 *
	 * @param scope
	 *        The window's sub-session, or any {@link TypedAnnotatable} a test stands in with; may be
	 *        <code>null</code>, which registers nothing.
	 */
	public static void register(TypedAnnotatable scope, ChatWindowOffers offers) {
		TypedAnnotatable window = windowScope(scope);
		if (window == null) {
			return;
		}
		Set<ChatWindowOffers> set = window.mkSet(OFFERS);
		synchronized (set) {
			set.add(offers);
		}
	}

	/**
	 * Undoes one {@link #register(TypedAnnotatable, ChatWindowOffers)}.
	 */
	public static void unregister(TypedAnnotatable scope, ChatWindowOffers offers) {
		TypedAnnotatable window = windowScope(scope);
		Set<ChatWindowOffers> set = window == null ? null : window.get(OFFERS);
		if (set == null) {
			return;
		}
		synchronized (set) {
			set.remove(offers);
		}
	}

	/**
	 * The scope the offers of a window are kept on: the window's own sub-session for a sub-session
	 * derived from it (an agent run's), the scope itself otherwise.
	 */
	private static TypedAnnotatable windowScope(TypedAnnotatable scope) {
		if (scope instanceof TLSubSessionContext subSession) {
			return ReactWindowRegistry.windowSubSession(subSession);
		}
		return scope;
	}

	/**
	 * Lets an agent run in this window write {@code channel} under the name it is configured with.
	 *
	 * <p>
	 * Called by {@link ChatConversationControl} for each entry of its {@code present} option, and
	 * undone when that control is disposed. Nothing else opens a channel to the agent: the allow
	 * list is the application's statement about which part of its page an agent may drive, and a
	 * channel nobody named stays closed.
	 * </p>
	 *
	 * @param name
	 *        The channel name the tool call has to use - the configured name, not a display name.
	 * @param channel
	 *        The resolved channel.
	 */
	public void allowPresenting(String name, ViewChannel channel) {
		if (name == null || name.isBlank() || channel == null) {
			return;
		}
		_presentable.put(name.trim(), channel);
	}

	/**
	 * Undoes one {@link #allowPresenting(String, ViewChannel)}, for a control that goes away.
	 *
	 * @param name
	 *        The channel name.
	 * @param channel
	 *        The channel that was registered; a later registration of another channel under the
	 *        same name is left alone.
	 */
	public void denyPresenting(String name, ViewChannel channel) {
		if (name == null || channel == null) {
			return;
		}
		_presentable.remove(name.trim(), channel);
	}

	/**
	 * Lets an agent run in this window run {@code command} under its name.
	 *
	 * <p>
	 * Called by {@link ChatConversationControl} for each of its {@code <agent-commands>} while it is
	 * displayed, and undone when it is no longer. Nothing else offers a command to the agent.
	 * </p>
	 */
	public void offerCommand(PageCommand command) {
		_commands.put(command.name(), command);
	}

	/**
	 * Undoes one {@link #offerCommand(PageCommand)}, for a control that is no longer displayed; a
	 * later offer of another command under the same name is left alone.
	 */
	public void withdrawCommand(PageCommand command) {
		_commands.remove(command.name(), command);
	}

	/**
	 * Lets a conversation created through the control be about the object on the given channel - the
	 * {@code subject} of a {@code <chat-conversation>} - for as long as its element is displayed.
	 *
	 * <p>
	 * Read when the conversation comes into being, by {@link #subject()}, in the first send of a
	 * conversation, which creates it ({@link ChatControl#CMD_SEND}): a conversation is about what the
	 * page shows when it is created, and is stamped before its first message is sent.
	 * </p>
	 */
	public void offerSubject(ViewChannel channel) {
		_subject = channel;
	}

	/**
	 * Undoes one {@link #offerSubject(ViewChannel)}, for an element that is no longer displayed; a
	 * later offer of another channel is left alone.
	 */
	public void withdrawSubject(ViewChannel channel) {
		if (_subject == channel) {
			_subject = null;
		}
	}

	/**
	 * What a conversation created now through the control is about, or <code>null</code> for nothing.
	 *
	 * <p>
	 * A transient object - the row of an evaluation the presentation pane shows - is no subject: the
	 * stored conversation could not refer to it.
	 * </p>
	 *
	 * @see ChatControl#singleObject(Object)
	 */
	public TLObject subject() {
		ViewChannel channel = _subject;
		TLObject result = channel == null ? null : ChatControl.singleObject(channel.get());
		return result == null || result.tTransient() ? null : result;
	}

	/**
	 * Lets the first message of a conversation created through the control create the conversation's
	 * subject, while no object stands in the {@link #offerSubject(ViewChannel) subject channel} - the
	 * {@code subject-factory} of a {@code <chat-conversation>} - for as long as its element is
	 * displayed.
	 *
	 * <p>
	 * Read by {@link #subjectFactory()}, in the first send of a conversation
	 * ({@link ChatControl#CMD_SEND}).
	 * </p>
	 */
	public void offerSubjectFactory(ChatSubjectFactory factory) {
		_subjectFactory = factory;
	}

	/**
	 * Undoes one {@link #offerSubjectFactory(ChatSubjectFactory)}, for an element that is no longer
	 * displayed; a later offer of another factory is left alone.
	 */
	public void withdrawSubjectFactory(ChatSubjectFactory factory) {
		if (_subjectFactory == factory) {
			_subjectFactory = null;
		}
	}

	/**
	 * What creates the subject of a conversation created now through the control, when no
	 * {@link #subject()} stands there; <code>null</code> for nothing.
	 */
	public ChatSubjectFactory subjectFactory() {
		return _subjectFactory;
	}

	/**
	 * Lets a message sent through the control be told what the page states about the situation - the
	 * {@code <context>} and {@code <selection/>} of a {@code <chat-conversation>} - for as long as
	 * its element is displayed.
	 *
	 * <p>
	 * Read when a message is sent, by {@link #facts()}, so the run is told what the page states at
	 * that moment.
	 * </p>
	 *
	 * @param facts
	 *        Evaluates the facts as the page states them now.
	 */
	public void offerFacts(Supplier<List<EnvironmentFact>> facts) {
		_facts = facts;
	}

	/**
	 * Undoes one {@link #offerFacts(Supplier)}, for an element that is no longer displayed; a later
	 * offer is left alone.
	 */
	public void withdrawFacts(Supplier<List<EnvironmentFact>> facts) {
		if (_facts == facts) {
			_facts = null;
		}
	}

	/** What the page states about the situation now; empty while it states nothing. */
	public List<EnvironmentFact> facts() {
		Supplier<List<EnvironmentFact>> facts = _facts;
		return facts == null ? List.of() : facts.get();
	}

	/** The channel {@code name}, or <code>null</code> when the control does not offer it. */
	public ViewChannel presentable(String name) {
		return name == null ? null : _presentable.get(name.trim());
	}

	/** The names an agent may present into through the control, for telling the model what it may use. */
	public Set<String> presentableNames() {
		return new TreeSet<>(_presentable.keySet());
	}

	/**
	 * The channel {@code name} an agent running in {@code scope}'s window may write, across every
	 * chat rendered there.
	 *
	 * <p>
	 * The window rather than the chat is the unit, because that is what a run knows about itself:
	 * the agent thread runs in a sub-session derived from the window's (see
	 * {@code ChatProcessor.AIBackgroundTask}), which names the window through
	 * {@link ReactWindowRegistry#windowSubSession(TLSubSessionContext)}, while which of possibly
	 * several chat elements on that page it was sent through is not something the tool layer is told.
	 * </p>
	 *
	 * <p>
	 * <b>So the allow list of a window is the union of its chats' lists.</b> Two conversations on
	 * one window - a page's own and a {@code <chat-dock>}'s, say - each naming a channel means a run
	 * in either of them may write both. That is the honest consequence of what a run can be asked
	 * about itself, and it is bounded by the same thing the whole feature is bounded by: nothing is
	 * writable that no element of that window named, and every object still resolves with the
	 * acting user's rights. A host that needs the two kept apart gives them separate windows.
	 * </p>
	 *
	 * <p>
	 * <b>A run writes only into the chats of its own account.</b> A login in the window builds
	 * its chat controls anew for the new person, while a run of the person before goes on; the offers
	 * of another account offer that run nothing.
	 * </p>
	 *
	 * @param scope
	 *        The window's sub-session. May be <code>null</code>, which offers nothing.
	 * @param name
	 *        The channel name the agent asked for.
	 * @param account
	 *        The account the run acts for; <code>null</code> asks the chats of every account.
	 * @return The channel, or <code>null</code> when no chat in that window allows it.
	 */
	public static ViewChannel presentable(TypedAnnotatable scope, String name, Person account) {
		for (ChatWindowOffers binding : bindings(scope, account)) {
			ViewChannel channel = binding.presentable(name);
			if (channel != null) {
				return channel;
			}
		}
		return null;
	}

	/**
	 * Every channel name an agent running in {@code scope}'s window may write, for the refusal that
	 * has to say what <em>is</em> allowed.
	 *
	 * @param scope
	 *        The window's sub-session. May be <code>null</code>, which offers nothing.
	 * @param account
	 *        The account the run acts for; <code>null</code> asks the chats of every account.
	 * @return The names, sorted; never <code>null</code>.
	 * @see #presentable(TypedAnnotatable, String, Person)
	 */
	public static Set<String> presentableNames(TypedAnnotatable scope, Person account) {
		Set<String> names = new TreeSet<>();
		for (ChatWindowOffers binding : bindings(scope, account)) {
			names.addAll(binding._presentable.keySet());
		}
		return names;
	}

	/**
	 * The command {@code name} an agent running in {@code scope}'s window may run, across every chat
	 * rendered there.
	 *
	 * <p>
	 * The window is the unit for the reason it is for {@link #presentable(TypedAnnotatable, String,
	 * Person) channels}, and a run reaches only the chats of its own account.
	 * </p>
	 *
	 * @param scope
	 *        The window's sub-session. May be <code>null</code>, which offers nothing.
	 * @param name
	 *        The command name the agent asked for.
	 * @param account
	 *        The account the run acts for; <code>null</code> asks the chats of every account.
	 * @return The command, or <code>null</code> when no displayed chat of that window offers it.
	 */
	public static PageCommand command(TypedAnnotatable scope, String name, Person account) {
		if (name == null) {
			return null;
		}
		String key = name.trim();
		for (ChatWindowOffers binding : bindings(scope, account)) {
			PageCommand command = binding._commands.get(key);
			if (command != null) {
				return command;
			}
		}
		return null;
	}

	/**
	 * Every command an agent running in {@code scope}'s window may run, for telling the model what
	 * it may use.
	 *
	 * @param scope
	 *        The window's sub-session. May be <code>null</code>, which offers nothing.
	 * @param account
	 *        The account the run acts for; <code>null</code> asks the chats of every account.
	 * @return The commands, sorted by name, the one {@link #command(TypedAnnotatable, String, Person)}
	 *         finds for a name that two chats offer; never <code>null</code>.
	 */
	public static List<PageCommand> commands(TypedAnnotatable scope, Person account) {
		Map<String, PageCommand> byName = new TreeMap<>();
		for (ChatWindowOffers binding : bindings(scope, account)) {
			for (PageCommand command : binding._commands.values()) {
				byName.putIfAbsent(command.name(), command);
			}
		}
		return new ArrayList<>(byName.values());
	}

	/**
	 * The offers of every chat control displayed in {@code scope}'s window for the given account, or
	 * for every account when it is <code>null</code>.
	 */
	private static List<ChatWindowOffers> bindings(TypedAnnotatable scope, Person account) {
		if (scope == null) {
			return List.of();
		}
		Set<ChatWindowOffers> set = windowScope(scope).get(OFFERS);
		if (set == null || set.isEmpty()) {
			return List.of();
		}
		List<ChatWindowOffers> result = new ArrayList<>();
		synchronized (set) {
			for (ChatWindowOffers binding : set) {
				if (account == null || account.equals(binding._account)) {
					result.add(binding);
				}
			}
		}
		return result;
	}
}
