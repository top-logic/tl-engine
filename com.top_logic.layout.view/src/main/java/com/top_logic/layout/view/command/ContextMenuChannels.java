/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.top_logic.layout.react.control.overlay.ContextMenuTarget;
import com.top_logic.layout.react.control.overlay.ContextMenuTargetSink;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelWrites;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;

/**
 * The channels of a context menu telling its commands what the menu was opened on.
 *
 * <p>
 * The channels are visible to the menu and its content only, see {@link #install(ViewContext)}. The
 * content reports the element the user asked the menu for through the {@link ContextMenuTargetSink},
 * the menu {@link #publish(ContextMenuTarget) publishes} the report when it opens. A report counts for one opening:
 * a menu opened without one was opened on no element, and both channels are empty.
 * </p>
 */
public class ContextMenuChannels implements ContextMenuTargetSink {

	/** What a menu opened on no element acts on. */
	private static final ContextMenuTarget NOTHING = ContextMenuTarget.only(null);

	/** The channel receiving {@link ContextMenuTarget#target()}, {@code null} for none. */
	private final ViewChannel _target;

	/** The channel receiving {@link ContextMenuTarget#clicked()}, {@code null} for none. */
	private final ViewChannel _clicked;

	/** What the next opening was requested on. */
	private ContextMenuTarget _reported = NOTHING;

	/**
	 * Creates {@link ContextMenuChannels}.
	 *
	 * @param targetName
	 *        Name of the channel holding the objects the menu acts on, {@code null} for none.
	 * @param clickedName
	 *        Name of the channel holding the object the menu was opened on, {@code null} for none.
	 */
	public ContextMenuChannels(String targetName, String clickedName) {
		_target = channel(targetName);
		_clicked = channel(clickedName);
	}

	private static ViewChannel channel(String name) {
		return name == null ? null : new DefaultViewChannel(name);
	}

	/**
	 * The channels to observe while the menu is displayed.
	 */
	public List<ViewChannel> channels() {
		List<ViewChannel> result = new ArrayList<>(2);
		if (_target != null) {
			result.add(_target);
		}
		if (_clicked != null) {
			result.add(_clicked);
		}
		return result;
	}

	/**
	 * The context of the menu's commands and content: the given one with the channels, and with this
	 * sink in place of the one of a menu further out.
	 *
	 * <p>
	 * A menu without channels has no use for a report. Its content reports to nobody then, also not
	 * to a menu further out, which does not open there.
	 * </p>
	 */
	public ViewContext install(ViewContext outer) {
		ViewContext result = outer;
		for (ViewChannel channel : channels()) {
			result = result.withLocalChannel(((DefaultViewChannel) channel).getName(), channel);
		}
		return result.withScope(ContextMenuTargetSink.class, channels().isEmpty() ? null : this);
	}

	@Override
	public void openingOn(ContextMenuTarget target) {
		_reported = target;
	}

	/**
	 * What the opening of the menu was requested on. Counts for one opening only.
	 */
	public ContextMenuTarget takeReported() {
		ContextMenuTarget reported = _reported;
		_reported = NOTHING;
		return reported;
	}

	/**
	 * Writes the given target to the channels, to both or to none.
	 *
	 * @see ChannelWrites#setAll(Map)
	 */
	public void publish(ContextMenuTarget target) {
		Map<ViewChannel, Object> values = new LinkedHashMap<>();
		if (_target != null) {
			values.put(_target, target.target());
		}
		if (_clicked != null) {
			values.put(_clicked, target.clicked());
		}
		ChannelWrites.setAll(values);
	}

}
