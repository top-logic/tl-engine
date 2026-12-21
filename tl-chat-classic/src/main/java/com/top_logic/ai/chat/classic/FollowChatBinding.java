/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.classic;

import com.top_logic.ai.chat.layout.ChatSessionManager.ActiveSessionListener;
import com.top_logic.ai.chat.layout.ChatSessionRegistry;
import com.top_logic.ai.chat.layout.TaskProgressTracker;
import com.top_logic.ai.chat.view.ChatSessionIds;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.listener.Registration;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.DirtyConfirmDialogControl;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.window.Interaction;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ChannelRefFormat;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.model.TLObject;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.util.TLContextManager;

/**
 * {@link ViewBinding} that opens the chat the server makes the active one of the window in the view.
 *
 * <p>
 * A command of the classic UI that starts a chat with {@code chatStart} has no channel of the view to
 * write the chat to. This binding writes it there: the chat that is active when the view is built,
 * and every chat the server switches to afterwards, at once, also while the view is hidden. A chat
 * the user opens in the view itself is reported by the view and not written here.
 * </p>
 *
 * <p>
 * The channel decides: a listener of the channel that answers the write with another value keeps that
 * value.
 * </p>
 */
@Label("Follow started chats")
public class FollowChatBinding extends AbstractConfiguredInstance<FollowChatBinding.Config> implements ViewBinding {

	/**
	 * Configuration options for {@link FollowChatBinding}.
	 */
	@TagName("follow-chat")
	public interface Config extends PolymorphicConfiguration<FollowChatBinding> {

		/**
		 * @see #getChatId()
		 */
		String CHAT_ID = "chat-id";

		/**
		 * @see #getChannel()
		 */
		String CHANNEL = "channel";

		/**
		 * The chat to follow: the {@code chat-id} of the chat elements in the view, which is also the
		 * name given to {@code chatStart}.
		 */
		@Mandatory
		@Name(CHAT_ID)
		String getChatId();

		/**
		 * The channel of the view that holds the open chat, the {@code input} of its
		 * {@code <chat-conversation>}.
		 */
		@Mandatory
		@Name(CHANNEL)
		@Format(ChannelRefFormat.class)
		ChannelRef getChannel();
	}

	/**
	 * Creates a {@link FollowChatBinding} from configuration.
	 */
	public FollowChatBinding(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	public Registration bind(ViewContext context) {
		TLSubSessionContext window = TLContextManager.getSubSession();
		TaskProgressTracker chat =
			ChatSessionRegistry.tracker(window, getConfig().getChatId(), window.getPerson());
		Follower follower = new Follower(context, context.resolveChannel(getConfig().getChannel()), window, chat);
		follower.start();
		return follower;
	}

	/**
	 * Writes the active chat of one window onto the channel of one instance of the view.
	 */
	private static final class Follower implements ActiveSessionListener, Registration {

		private final ViewContext _context;

		private final ViewChannel _channel;

		private final TLSubSessionContext _window;

		private final TaskProgressTracker _chat;

		private Registration _registration = Registration.NONE;

		Follower(ViewContext context, ViewChannel channel, TLSubSessionContext window, TaskProgressTracker chat) {
			_context = context;
			_channel = channel;
			_window = window;
			_chat = chat;
		}

		/** Opens the chat that is active now, and follows the switches from now on. */
		void start() {
			_registration = _chat.addActiveSessionListener(this);
			open(_chat.getActiveSessionId());
		}

		@Override
		public void activeSessionChanged(String sessionId, Person owner) {
			// A command of the classic UI does not hold the control trees.
			try (Interaction interaction = _context.getWindowRegistry().beginInteraction()) {
				// While waiting for the trees, the view may have been disposed, or another chat may have
				// become the active one, which is opened by whoever activated it.
				if (isActive() && sessionId.equals(_chat.getActiveSessionId())) {
					open(sessionId);
				}
			}
		}

		private void open(String sessionId) {
			TLObject session = ChatSessionIds.accessibleSession(sessionId, _window.getPerson(),
				SimpleBoundCommandGroup.READ);
			if (session == null || session.equals(ChatSessionIds.sessionOf(_channel.get()))) {
				return;
			}
			try {
				_channel.set(session);
			} catch (ChannelVetoException ex) {
				// The chat is started whether or not the view can leave what it shows. As for a command
				// of the view, the user decides about the unsaved changes.
				DialogManager dialogs = _context.getDialogManager();
				if (dialogs == null) {
					Logger.warn("No dialog manager to ask about the unsaved changes.", FollowChatBinding.class);
					return;
				}
				DirtyConfirmDialogControl.openDialog(_context, dialogs, ex.getDirtyHandlers(),
					ex.getContinuation(), ex.getRollback());
			}
		}

		@Override
		public void dispose() {
			_registration.dispose();
		}

		@Override
		public boolean isActive() {
			return _registration.isActive();
		}
	}

}
