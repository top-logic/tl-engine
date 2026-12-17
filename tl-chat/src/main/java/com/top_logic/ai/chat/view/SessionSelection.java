/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.model.TLObject;

/**
 * The {@code input} channel of a {@code <chat-conversation>}, in both directions: which
 * conversation the browser is told to show, and what becomes of the one it reports.
 *
 * <p>
 * <b>The channel is the selection.</b> The browser shows what the channel holds, and a session it
 * reports - one it created on a first send, or one the user opened in it - is only a proposal. A host
 * that binds a conversation to something else on the page (one per project, say) answers the write
 * from its own channel listener: it refuses the reported session and writes its own, or none. That
 * answer has to win, so what is pushed to the browser afterwards is read from the channel, never
 * taken from the report (#576).
 * </p>
 *
 * <p>
 * <b>A refusal is a write the browser must follow even when nothing changes.</b> A host that writes
 * back the empty channel it had leaves {@code selected} at {@code ""} - the value it had before the
 * browser reported its session. Unchanged state is no news to the browser, so every
 * refusal also counts up {@code selectedCorrections}, and the browser follows the channel whenever
 * that count moves.
 * </p>
 */
final class SessionSelection {

	/**
	 * State key: the id of the conversation the channel holds, empty for a new one that is not stored
	 * yet, and for none.
	 */
	static final String SELECTED = "selected";

	/**
	 * State key: whether the channel holds no conversation at all, not even a new one, so that there
	 * is nothing to write a message into.
	 */
	static final String NONE_CHOSEN = "noneChosen";

	/** State key: how often the channel refused a session the browser reported. */
	static final String CORRECTIONS = "selectedCorrections";

	private final ViewChannel _channel;

	private final BiConsumer<String, Object> _state;

	private final Supplier<Person> _user;

	private final Supplier<TLObject> _newDraft;

	private final Consumer<TLObject> _selected;

	/** Whether the channel is being written with what the browser reported. */
	private boolean _publishing;

	private int _corrections;

	/**
	 * Creates a {@link SessionSelection}.
	 *
	 * @param channel
	 *        The {@code input} channel.
	 * @param state
	 *        Where the browser's state is written.
	 * @param user
	 *        The acting account; a session it may not read is never selected.
	 * @param newDraft
	 *        Creates the new conversation the channel gets when the browser left the one it holds.
	 * @param selected
	 *        Told the session the browser is told to show whenever it is told: a
	 *        {@link TLObject#tTransient() transient} one for a new conversation, <code>null</code>
	 *        for none.
	 */
	SessionSelection(ViewChannel channel, BiConsumer<String, Object> state, Supplier<Person> user,
			Supplier<TLObject> newDraft, Consumer<TLObject> selected) {
		_channel = channel;
		_state = state;
		_user = user;
		_newDraft = newDraft;
		_selected = selected;
	}

	/**
	 * The listener the channel is followed with.
	 *
	 * <p>
	 * It reads the channel instead of taking the value it is handed: a listener that writes the
	 * channel again notifies the listeners behind it before they are told of the first write, so the
	 * value a later listener is handed may already be overwritten.
	 * </p>
	 */
	ViewChannel.ChannelListener listener() {
		return (sender, oldValue, newValue) -> {
			if (!_publishing) {
				apply();
			}
		};
	}

	/** Tells the browser what the channel holds now. */
	void apply() {
		select(selectedId());
	}

	/**
	 * The session the browser is told to show: a {@link TLObject#tTransient() transient} one for a
	 * new conversation, <code>null</code> when the channel holds none the account may read.
	 */
	TLObject selected() {
		TLObject session = ChatSessionIds.sessionOf(_channel.get());
		return session == null || (!session.tTransient() && selectedId().isEmpty()) ? null : session;
	}

	private void select(String id) {
		TLObject session = selected();
		_state.accept(SELECTED, id);
		_state.accept(NONE_CHOSEN, Boolean.valueOf(session == null));
		_selected.accept(session);
	}

	/**
	 * Writes the session the browser reported onto the channel, and tells the browser what the
	 * channel holds after every listener has answered.
	 *
	 * <p>
	 * A browser that left the stored conversation of the channel shows a new one, which the channel
	 * gets. It does not replace a new conversation the channel holds already, nor an empty channel:
	 * the browser then only followed the channel.
	 * </p>
	 *
	 * @param id
	 *        The id the browser reported, empty for a new conversation.
	 * @param session
	 *        The session that id names, if the acting account may read it, otherwise
	 *        <code>null</code>.
	 */
	void publish(String id, TLObject session) {
		_publishing = true;
		try {
			if (!id.isEmpty()) {
				_channel.set(session);
			} else {
				TLObject left = ChatSessionIds.sessionOf(_channel.get());
				if (left != null && !left.tTransient()) {
					_channel.set(_newDraft.get());
				}
			}
		} finally {
			_publishing = false;
		}
		String held = selectedId();
		select(held);
		if (!held.equals(id)) {
			_state.accept(CORRECTIONS, Integer.valueOf(++_corrections));
		}
	}

	private String selectedId() {
		return ChatSessionIds.selectedId(_channel.get(), _user.get());
	}

}
