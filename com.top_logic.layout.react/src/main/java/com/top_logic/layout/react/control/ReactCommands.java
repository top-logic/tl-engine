/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control;

import java.io.StringWriter;
import java.util.Map;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.json.JSON;
import com.top_logic.common.json.gstream.JsonWriter;
import com.top_logic.basic.config.json.JsonConfigurationWriter;
import com.top_logic.layout.form.values.edit.ConfigLabelProvider;
import com.top_logic.layout.react.control.identity.ObjectIdTranslation;
import com.top_logic.layout.react.control.upload.UploadArguments;

/**
 * Derivations from a {@link ReactCommand} item: its dispatch arguments and its human-readable
 * description.
 *
 * <p>
 * The typed item is the single stored representation of a recorded step; both the wire/dispatch form
 * and the description are pure functions of it, computed on demand.
 * </p>
 */
public final class ReactCommands {

	private ReactCommands() {
		// Static utility.
	}

	/**
	 * The command's argument map — the form the {@code React} client sends and
	 * {@link ReactControl#executeCommand(String, Map)} dispatches: the item's properties as client
	 * JSON values (item-valued properties as their nested config-JSON), without the
	 * {@link ReactCommand#getAddress() address} and {@link ReactCommand#getName() name} envelope.
	 *
	 * @param command
	 *        The command item.
	 * @return The argument map (never {@code null}).
	 */
	public static Map<String, Object> arguments(ReactCommand command) {
		Map<String, Object> result = toJsonMap(command);
		result.remove(ReactCommand.ADDRESS);
		result.remove(ReactCommand.NAME);
		result.remove(ReactCommand.TARGET);
		return result;
	}

	/**
	 * The {@link #arguments(ReactCommand) arguments} for display: an {@link UploadArguments upload}
	 * lists the names of its files in place of their content.
	 *
	 * @param command
	 *        The command item.
	 * @return The argument map (never {@code null}).
	 */
	public static Map<String, Object> displayArguments(ReactCommand command) {
		if (!(command instanceof UploadArguments upload)) {
			return arguments(command);
		}
		UploadArguments withoutFiles = TypedConfiguration.copy(upload);
		withoutFiles.getFiles().clear();
		Map<String, Object> result = arguments(withoutFiles);
		result.put(UploadArguments.FILES,
			upload.getFiles().stream().map(file -> file.getContent().getName()).toList());
		return result;
	}

	/**
	 * Binds an argument map into the given argument interface, the reverse of
	 * {@link #arguments(ReactCommand)}.
	 *
	 * @param type
	 *        The argument interface.
	 * @param arguments
	 *        The arguments, {@code null} for none.
	 * @throws IllegalArgumentException
	 *         If the arguments do not match the interface.
	 */
	public static <A extends ReactCommand> A bind(Class<A> type, Map<String, Object> arguments) {
		try {
			return type.cast(
				ReactControl.bindArguments(TypedConfiguration.getConfigurationDescriptor(type), arguments));
		} catch (ConfigurationException ex) {
			throw new IllegalArgumentException("Arguments do not bind to " + type.getName() + ".", ex);
		}
	}

	/**
	 * A human-readable, localized description of the command: the item rendered through
	 * {@link ConfigLabelProvider}, whose template (the argument interface's label) interleaves
	 * descriptive text with the property values — so a recorded step reads as e.g. <em>Navigate to
	 * 'input-controls'</em> rather than the raw command and JSON. Item-valued properties (e.g. a row's
	 * {@link com.top_logic.layout.scripting.recorder.ref.ModelName}) render through their own labels,
	 * as do the keys a recorded step carries in its
	 * {@link com.top_logic.layout.react.control.identity.DisplayedObjectId object id properties}.
	 *
	 * @param command
	 *        The command item.
	 * @return The description.
	 */
	public static String describe(ReactCommand command) {
		ConfigLabelProvider labels = new ConfigLabelProvider();
		return labels.getLabel(ObjectIdTranslation.withKeyLabels(command, labels::getLabel));
	}

	/**
	 * The item's properties as a JSON value map (via {@link JsonConfigurationWriter} with the item's
	 * own descriptor, so no polymorphic type tag is emitted for the item itself).
	 */
	@SuppressWarnings("unchecked")
	private static Map<String, Object> toJsonMap(ReactCommand command) {
		try {
			StringWriter buffer = new StringWriter();
			try (JsonWriter json = new JsonWriter(buffer)) {
				new JsonConfigurationWriter(json).write(command.descriptor(), command);
			}
			return (Map<String, Object>) JSON.fromString(buffer.toString());
		} catch (Exception ex) {
			throw new IllegalArgumentException(
				"Cannot serialize command '" + command.getName() + "' on '" + command.getAddress() + "'.", ex);
		}
	}
}
