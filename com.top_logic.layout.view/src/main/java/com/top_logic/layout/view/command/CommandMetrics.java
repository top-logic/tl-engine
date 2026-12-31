/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.List;

import com.top_logic.basic.config.Location;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.util.Resources;
import com.top_logic.util.metrics.OperationMetrics;
import com.top_logic.util.metrics.OperationMetrics.Operation;
import com.top_logic.util.metrics.OperationMetrics.Running;
import com.top_logic.util.metrics.OperationResult;

/**
 * Metrics of the commands of views: how often they run, how long they compute, how they end, and which of
 * them are running.
 *
 * <p>
 * A command is identified by its view and its name. The time a command waits for an answer of the user, or for
 * a job in the background, does not count.
 * </p>
 *
 * @see CommandRun
 */
public class CommandMetrics {

	/** Metric with the number and the duration of the commands, split by their {@link OperationResult}. */
	public static final String COMMANDS = "tl.commands";

	/** Metric with the commands currently running. */
	public static final String RUNNING_COMMANDS = "tl.commands.running";

	/** Tag with the view declaring the command, relative to {@link ViewLoader#VIEW_BASE_PATH}. */
	public static final String VIEW_TAG = "view";

	/** Tag with the name of the command. */
	public static final String COMMAND_TAG = "command";

	/** Value of a tag that is not known. */
	private static final String UNKNOWN = "unknown";

	/** More than the commands of a large application. */
	private static final int LIMIT = 5000;

	private static final OperationMetrics METRICS = new OperationMetrics(
		COMMANDS, "Computing time of the commands of views, without waiting for the user.",
		RUNNING_COMMANDS, "Commands of views currently running.",
		LIMIT, VIEW_TAG, COMMAND_TAG);

	/**
	 * The commands currently running on this cluster node, the longest running first.
	 */
	public static List<Running> getRunning() {
		return METRICS.getRunning();
	}

	/**
	 * The metrics of the command with the given configuration.
	 */
	static Operation operation(ViewCommand.Config config) {
		return METRICS.operation(view(config.location()), name(config));
	}

	/** The path of the view, which the location embeds into a description of the source. */
	static String view(Location location) {
		String resource = location == null ? null : location.getResource();
		if (resource == null || resource.isEmpty()) {
			return UNKNOWN;
		}
		int base = resource.lastIndexOf(ViewLoader.VIEW_BASE_PATH);
		int start = base >= 0 ? base + ViewLoader.VIEW_BASE_PATH.length() : resource.lastIndexOf('/') + 1;
		int end = resource.indexOf(ViewLoader.VIEW_SUFFIX, start);
		return resource.substring(start, end < 0 ? resource.length() : end + ViewLoader.VIEW_SUFFIX.length());
	}

	/**
	 * The {@link ViewCommand.Config#getName() name} of the command, its label for a command without a name.
	 */
	private static String name(ViewCommand.Config config) {
		String name = config.getName();
		if (name != null) {
			return name;
		}
		ResKey label = config.getLabel();
		if (label != null) {
			return Resources.getLogInstance().getString(label);
		}
		Location location = config.location();
		return location == null || location.getLine() <= 0 ? UNKNOWN : "line " + location.getLine();
	}

}
