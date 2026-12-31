/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import jakarta.servlet.http.Part;

import com.top_logic.ai.chat.history.ChatHistoryService;
import com.top_logic.ai.chat.layout.ChatAttachments;
import com.top_logic.ai.chat.layout.ConversationRuntime;
import com.top_logic.ai.chat.layout.ConversationRuntimes;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ComputationEx2;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.Interaction;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLObject;
import com.top_logic.util.TLContext;
import com.top_logic.util.TLContextManager;

import de.haumacher.msgbuf.data.DataObject;
import de.haumacher.msgbuf.data.ReflectiveDataObject;

/**
 * Drives the commands of a {@code <chat-conversation>} as the browser sends them: a conversation
 * rendered in a window of the test thread's sub-session, for one account, and each command run
 * within an interaction of that window.
 *
 * <p>
 * For the tests that pin what a chat command answers - access, refusals, what a run is started
 * with - without a browser. The services a chat control reads (the view's column and field
 * services, the session service, and the model-based security that decides the access to a chat:
 * {@code AccessManager} and {@code SecurityConfigurationService}) have to be in the suite.
 * </p>
 */
public final class ChatCommandDriver {

	/** Start of the names of the channels {@link #ownInput(DefaultViewContext)} declares. */
	private static final String OWN_INPUT = "ownInput";

	/** The channel of the conversation {@link #window(Person)} renders. */
	private static final String WINDOW_INPUT = "windowInput";

	/** The {@code input} attribute of a {@code <chat-conversation>}, up to the channel name. */
	private static final String INPUT_ATTRIBUTE = ChatConversationElement.Config.INPUT + "='";

	/** A conversation whose state a test reads. */
	public static final class Conversation extends ChatConversationControl {

		/**
		 * The values written into the state, by key, in the order they were written; created on the
		 * first write, which the constructor of the super class makes before the fields of this
		 * class are initialized.
		 */
		private Map<String, List<Object>> _written;

		private final Person _account;

		/** See {@link #deliveredFrames()}. */
		private final List<String> _delivered = new CopyOnWriteArrayList<>();

		Conversation(DefaultViewContext context, ChatConversationElement.Config config) {
			super(context, config);
			_account = TLContextManager.getSubSession().getPerson();
		}

		/** The account the conversation was rendered for. */
		public Person account() {
			return _account;
		}

		@Override
		protected void putState(String key, Object value) {
			if (_written == null) {
				_written = new LinkedHashMap<>();
			}
			_written.computeIfAbsent(key, x -> new ArrayList<>()).add(value);
			super.putState(key, value);
		}

		/**
		 * The values written into the state under the given key since the last
		 * {@link #clearWritten()}, in the order they were written.
		 */
		public List<Object> written(String key) {
			return _written == null ? List.of() : List.copyOf(_written.getOrDefault(key, List.of()));
		}

		/** Forgets the values written into the state so far. */
		public void clearWritten() {
			_written = null;
		}

		@Override
		boolean deliver(List<String> frames) {
			boolean result = super.deliver(frames);
			if (result) {
				_delivered.addAll(frames);
			}
			return result;
		}

		/** The frames sent to the browser window so far, in their order. */
		public List<String> deliveredFrames() {
			return List.copyOf(_delivered);
		}

		/** What the control wrote into its state under the given key. */
		public Object state(String key) {
			return getState(key);
		}

		/**
		 * Writes the state again as a render does - what a browser reload of the window causes -,
		 * with the security checks on, as a request of a browser window runs.
		 */
		public void render() {
			ThreadContext.withSecurityChecks(true, this::onBeforeWrite);
		}
	}

	private final ReactWindowRegistry _registry;

	/** The sub-session of the driver's window, the one its conversations hang on. */
	private final TLSubSessionContext _subSession;

	/** The name of the driver's window. */
	private final String _window;

	private final DefaultViewContext _view;

	/** The channel of the conversation {@link #window(Person)} renders, declared on first use. */
	private ViewChannel _windowInput;

	private final Person _previousPerson;

	/**
	 * Creates a {@link ChatCommandDriver}.
	 *
	 * @param window
	 *        The name of the window the conversations are rendered in.
	 */
	public ChatCommandDriver(String window) {
		this(window, TLContextManager.getSubSession());
	}

	/**
	 * A driver of a browser window of its own: a sub-session of the test thread's session beside
	 * the test thread's, in which its conversations are rendered and its commands run.
	 *
	 * <p>
	 * For a test with windows of several accounts. Two accounts on one sub-session are one window
	 * whose person changed - a login in the window - and the window's chat then stops what the
	 * account before ran in it.
	 * </p>
	 *
	 * @see #ChatCommandDriver(String)
	 */
	public static ChatCommandDriver ownWindow(String window) {
		TLContext created = new TLContext();
		created.setSessionContext(TLContextManager.getSession());
		return new ChatCommandDriver(window, created);
	}

	private ChatCommandDriver(String window, TLSubSessionContext subSession) {
		_subSession = subSession;
		_window = window;
		subSession.getSessionContext().setIfAbsent(window, subSession);
		_previousPerson = subSession.getPerson();
		_registry = new ReactWindowRegistry(window + "-session");
		SSEUpdateQueue queue = _registry.getOrCreateQueue(window);
		_view = new DefaultViewContext(new DefaultReactContext("/app", window, queue, _registry));
	}

	/** Gives the sub-session back the account it had before; a window of its own is closed. */
	public void close() {
		_subSession.setPerson(_previousPerson);
		if (_subSession != TLContextManager.getSubSession()) {
			_subSession.getSessionContext().removeSubSession(_window);
		}
	}

	/**
	 * Runs the given computation in the driver's window, with the security checks on, as a request
	 * of a browser window runs. A window of its own sees what is committed now, as the next request
	 * of a browser window does.
	 */
	public <T> T inWindow(ComputationEx2<T, Exception, RuntimeException> job) throws Exception {
		ComputationEx2<T, Exception, RuntimeException> checked =
			() -> ThreadContext.<T, Exception, RuntimeException> withSecurityChecks(true, job);
		if (_subSession == TLContextManager.getSubSession()) {
			return checked.run();
		}
		return ThreadContextManager.inContext(_subSession, () -> {
			HistoryUtils.updateSessionRevision();
			return checked.run();
		});
	}

	/** {@link #inWindow(ComputationEx2)} for a computation that throws nothing checked. */
	private <T> T inWindowUnchecked(ComputationEx2<T, Exception, RuntimeException> job) {
		try {
			return inWindow(job);
		} catch (RuntimeException ex) {
			throw ex;
		} catch (Exception ex) {
			throw new RuntimeException(ex);
		}
	}

	/**
	 * A conversation rendered and displayed for the given account; its chat id is the driver's,
	 * named after the account, so two accounts are two conversations.
	 */
	public Conversation conversation(Person person) throws Exception {
		return conversation(person, "");
	}

	/**
	 * A conversation of the given configuration, rendered and displayed for the given account.
	 *
	 * @param content
	 *        The content of the {@code <chat-conversation>} element, e.g. a {@code <context>}.
	 */
	public Conversation conversation(Person person, String content) throws Exception {
		return conversation(person, "", content);
	}

	/**
	 * A conversation of the given configuration, rendered and displayed for the given account.
	 *
	 * @param attributes
	 *        Further attributes of the {@code <chat-conversation>} element, e.g. an {@code input}
	 *        naming a channel {@link #registerChannel(String, ViewChannel) registered} before; without
	 *        one, the conversation gets a channel with a new conversation that nothing else of the view uses.
	 * @param content
	 *        The content of the {@code <chat-conversation>} element, e.g. a {@code <context>}.
	 */
	public Conversation conversation(Person person, String attributes, String content) throws Exception {
		return inWindow(() -> render(person, attributes, content));
	}

	/**
	 * A {@code <chat-dock>} without content, rendered and displayed in the driver's window for the
	 * given account.
	 *
	 * @param attributes
	 *        The attributes of the {@code <chat-dock>} element, e.g. an {@code input} naming a channel
	 *        {@link #registerChannel(String, ViewChannel) registered} before.
	 */
	public ChatDockControl dock(Person person, String attributes) throws Exception {
		return dock(person, attributes, "");
	}

	/**
	 * A {@code <chat-dock>} with the given content, rendered and displayed in the driver's window for
	 * the given account.
	 *
	 * @param attributes
	 *        The attributes of the {@code <chat-dock>} element, see {@link #dock(Person, String)}.
	 * @param content
	 *        The elements the panel shows, as XML.
	 */
	public ChatDockControl dock(Person person, String attributes, String content) throws Exception {
		return inWindow(() -> {
			_subSession.setPerson(person);
			UIElement element = SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY.getInstance(
				(ChatDockElement.Config) TypedConfiguration.parse(
					CharacterContents.newContent("<chat-dock xmlns:config='http://www.top-logic.com/ns/config/6.0'"
						+ " config:interface='" + ChatDockElement.Config.class.getName() + "' " + attributes
						+ ">" + content + "</chat-dock>")));
			ChatDockControl control = (ChatDockControl) element.createControl(_view);
			control.attach();
			return control;
		});
	}

	/**
	 * Opens the given chat in the given control, as a pick in the chat list does: writes the
	 * control's {@code input} channel in the driver's window.
	 */
	public void open(ChatControl control, TLObject session) {
		inWindowUnchecked(() -> {
			control.input().set(session);
			return null;
		});
	}

	/** Declares a channel of the view the conversations are rendered in. */
	public void registerChannel(String name, ViewChannel channel) {
		_view.registerChannel(name, channel);
	}

	/**
	 * Declares a channel with a new conversation in the given view, and returns the attribute that makes it the
	 * {@link ChatConversationElement.Config#getInput() input} of a {@code <chat-conversation>}.
	 *
	 * <p>
	 * For a test in which nothing but the conversation itself uses the channel. Each call declares
	 * another channel, so that several conversations of one view do not share a selection.
	 * </p>
	 */
	static String ownInput(DefaultViewContext view) {
		int n = 1;
		while (view.hasChannel(OWN_INPUT + n)) {
			n++;
		}
		String name = OWN_INPUT + n;
		ViewChannel channel = new DefaultViewChannel(name);
		channel.set(ChatHistoryService.newDraft(null, null));
		view.registerChannel(name, channel);
		return INPUT_ATTRIBUTE + name + "'";
	}

	private Conversation render(Person person, String attributes, String content) throws Exception {
		_subSession.setPerson(person);
		String input = attributes.contains(INPUT_ATTRIBUTE) ? "" : ownInput(_view) + " ";
		Conversation control = new Conversation(_view,
			(ChatConversationElement.Config) TypedConfiguration.parse(
				CharacterContents.newContent("<chat-conversation xmlns:config='http://www.top-logic.com/ns/config/6.0'"
					+ " config:interface='" + ChatConversationElement.Config.class.getName() + "'"
					+ " " + input + attributes + ">" + content + "</chat-conversation>")));
		control.attach();
		return control;
	}

	/**
	 * The conversation of the driver's window, rendered and displayed for whoever is signed in to
	 * the window - what the window's tree shows again after a login in it. Every call renders a
	 * control on the same {@code input} channel, which holds a new conversation at first.
	 *
	 * @param person
	 *        The account signed in to the window; <code>null</code> for a visitor.
	 */
	public Conversation window(Person person) throws Exception {
		return inWindow(() -> renderWindow(person));
	}

	private Conversation renderWindow(Person person) throws Exception {
		_subSession.setPerson(person);
		windowInput();
		Conversation control = new Conversation(_view,
			(ChatConversationElement.Config) TypedConfiguration.parse(
				CharacterContents.newContent("<chat-conversation xmlns:config='http://www.top-logic.com/ns/config/6.0'"
					+ " config:interface='" + ChatConversationElement.Config.class.getName() + "' "
					+ INPUT_ATTRIBUTE + WINDOW_INPUT + "'/>")));
		control.attach();
		return control;
	}

	/**
	 * The {@code input} channel of the conversations {@link #window(Person)} renders, declared on
	 * first use with a new conversation.
	 */
	public ViewChannel windowInput() {
		if (_windowInput == null) {
			_windowInput = new DefaultViewChannel(WINDOW_INPUT);
			_windowInput.set(ChatHistoryService.newDraft(null, null));
			_view.registerChannel(WINDOW_INPUT, _windowInput);
		}
		return _windowInput;
	}

	/** The scope the model listeners of the driver's window register on. */
	public ModelScope modelScope() {
		return _registry.getOrCreateModelScope(_window);
	}

	/**
	 * Delivers the changes committed since the last delivery to the controls of the driver's window,
	 * as the window's model events deliver them to a browser window.
	 */
	public void deliverCommits() {
		inWindowUnchecked(() -> {
			((GlobalModelEventForwarder) _registry.getOrCreateModelScope(_window)).synthesizeModelEvents();
			return null;
		});
	}

	/**
	 * Makes the given account the one the next commands act as, in every conversation of the
	 * driver's window; <code>null</code> is a window nobody is signed in to.
	 */
	public void actAs(Person person) {
		_subSession.setPerson(person);
	}

	/** The runtime of the conversation the control shows, <code>null</code> for none. */
	public static ConversationRuntime runtime(ChatControl control) {
		return control.shownRuntime();
	}

	/** The id of the stored conversation the control shows, <code>null</code> for a new one or none. */
	public static String shownSessionId(ChatControl control) {
		ConversationRuntime runtime = control.shownRuntime();
		return runtime == null ? null : runtime.sessionId();
	}

	/**
	 * The files the account of the given conversation attached to the message being written in the
	 * given chat session; <code>null</code> for the new conversation the control shows.
	 */
	public static ChatAttachments attachments(Conversation control, String sessionId) {
		ConversationRuntime runtime = sessionId == null ? control.shownRuntime() : ConversationRuntimes.of(sessionId);
		return runtime.attachments(control.account());
	}

	/**
	 * Runs a command as the browser sends it, and answers with the properties of its reply that
	 * are set, by their names in the answer.
	 */
	public Map<String, Object> command(ChatControl control, String name, Map<String, Object> arguments) {
		return fields(inWindowUnchecked(() -> {
			try (Interaction interaction = _registry.beginInteraction()) {
				return control.executeClientCommand(name, arguments);
			}
		}));
	}

	/**
	 * Runs a command as a consumer other than the browser sends it - a script, or an agent that
	 * operates the page -, and answers with the properties of its reply that are set.
	 *
	 * @see ChatControl#executeCommand(String, Map)
	 */
	public Map<String, Object> commandNotFromBrowser(ChatControl control, String name, Map<String, Object> arguments) {
		return fields(inWindowUnchecked(() -> {
			try (Interaction interaction = _registry.beginInteraction()) {
				return control.executeCommand(name, arguments);
			}
		}));
	}

	/**
	 * Reads what the data route of the conversation answers for the given key, as the browser reads
	 * a transcript; <code>null</code> for a key that names nothing the account may read.
	 */
	public BinaryData data(ChatControl control, String key) {
		return inWindowUnchecked(() -> control.getDownloadData(key));
	}

	/**
	 * Uploads one file to the conversation the next send creates, as the bridge's upload does, and
	 * answers with the reply.
	 */
	public Map<String, Object> upload(ChatControl control, String fileName, String contentType, byte[] content) {
		return upload(control, null, fileName, contentType, content);
	}

	/**
	 * Uploads one file to the given chat session of the conversation, as the bridge's upload does,
	 * and answers with the reply.
	 *
	 * @param sessionId
	 *        The chat the file is attached in; <code>null</code> sends no
	 *        {@link ChatControl#UPLOAD_SESSION_PART}, which is the conversation the next send creates.
	 */
	public Map<String, Object> upload(ChatControl control, String sessionId, String fileName, String contentType,
			byte[] content) {
		List<Part> parts = new ArrayList<>();
		if (sessionId != null) {
			parts.add(textPart(ChatControl.UPLOAD_SESSION_PART, sessionId));
		}
		parts.add(filePart(fileName, contentType, content));
		return fields(inWindowUnchecked(() -> {
			try (Interaction interaction = _registry.beginInteraction()) {
				return control.handleUpload(null, parts);
			}
		}));
	}

	/**
	 * The properties of the given reply that are set, by their names in the answer to the command.
	 */
	private static Map<String, Object> fields(DataObject reply) {
		if (reply == null) {
			return Map.of();
		}
		ReflectiveDataObject message = (ReflectiveDataObject) reply;
		Map<String, Object> result = new LinkedHashMap<>();
		for (String property : message.properties()) {
			Object value = message.get(property);
			if (value != null) {
				result.put(property, value);
			}
		}
		return result;
	}

	/** A multipart part of a form field, as the servlet container hands it to an upload. */
	private static Part textPart(String name, String value) {
		byte[] content = value.getBytes(StandardCharsets.UTF_8);
		return (Part) Proxy.newProxyInstance(Part.class.getClassLoader(), new Class<?>[] { Part.class },
			(proxy, method, args) -> switch (method.getName()) {
				case "getName" -> name;
				case "getSize" -> Long.valueOf(content.length);
				case "getInputStream" -> new ByteArrayInputStream(content);
				default -> null;
			});
	}

	/** A multipart part of a file, as the servlet container hands it to an upload. */
	private static Part filePart(String fileName, String contentType, byte[] content) {
		return (Part) Proxy.newProxyInstance(Part.class.getClassLoader(), new Class<?>[] { Part.class },
			(proxy, method, args) -> switch (method.getName()) {
				case "getName" -> UploadSupport.FILE_PART;
				case "getSubmittedFileName" -> fileName;
				case "getContentType" -> contentType;
				case "getSize" -> Long.valueOf(content.length);
				case "getInputStream" -> new ByteArrayInputStream(content);
				default -> null;
			});
	}
}
