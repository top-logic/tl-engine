/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.List;

import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.view.channel.ViewChannel;

/**
 * {@link CommandModel} working on the values of {@link ViewChannel}s.
 *
 * <p>
 * Tells which channels the command reads, so that a command can be found by what it works on - the
 * commands on the object selected in a list, say, see {@link SelectionCommands}. A command that
 * works on something else - the form or the table contributing it - is no such command, even if that
 * form or table displays the value of a channel.
 * </p>
 */
public interface ChannelCommandModel extends CommandModel {

	/**
	 * The channels the command takes its arguments from, in the order they are declared; empty for a
	 * command without inputs.
	 */
	List<ViewChannel> getInputChannels();

}
