/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.button.UploadCommandModel;
import com.top_logic.layout.react.control.upload.FileChooserDisplay;
import com.top_logic.layout.react.control.upload.FileRequest;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.DeletedObjects;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link ViewCommandModel} for an {@link UploadCommand}: runs the command's action chain once per
 * uploaded file, sequentially.
 *
 * <p>
 * The files are processed as an {@link UploadSequence}: independently of each other, a failing one
 * being reported to the user. A file that is not of an {@link #getAccept() accepted type} is reported
 * in the same way, without running the chain for it.
 * </p>
 *
 * <p>
 * Running the command - by an entry of a menu, the activation of a row - {@link FileRequest asks the
 * user for the files}. The files picked belong to the value the trigger has supplied, the row; the
 * inputs and the rules are evaluated anew when they arrive.
 * </p>
 *
 * <p>
 * Like every {@link ViewCommandModel}, the model runs the actions in the context it was created
 * with, wherever its button is shown.
 * </p>
 */
public class ViewUploadCommandModel extends ViewCommandModel implements UploadCommandModel {

	private final UploadCommand _uploadCommand;

	private final boolean _triggered;

	/**
	 * Creates a new {@link ViewUploadCommandModel} without a trigger supplying a value.
	 *
	 * @param context
	 *        The context the actions run in.
	 */
	public ViewUploadCommandModel(ViewContext context, UploadCommand command, UploadCommand.Config config,
			ViewChannel inputChannel, ViewExecutabilityRule rule) {
		this(context, command, config, inputChannel == null ? List.of() : List.of(inputChannel), ActionScope.NONE,
			rule);
	}

	/**
	 * Creates a new {@link ViewUploadCommandModel} for a command reading the given input channels.
	 *
	 * <p>
	 * The actions run with each uploaded file in turn. The rules decide before any file exists, over
	 * the arguments with the file being {@code null}.
	 * </p>
	 *
	 * @param context
	 *        The context the actions run in.
	 * @param inputChannels
	 *        The channels of the {@link UploadCommand.Config#getInputs() inputs}, in their order.
	 * @param trigger
	 *        The scope the trigger of the command supplies in addition to the file,
	 *        {@link ActionScope#NONE} for a trigger supplying nothing.
	 * @param rule
	 *        The rule of the command, built by
	 *        {@link ViewExecutabilityRules#build(ViewCommand.Config, ActionScope, ViewContext)}, so that
	 *        its configured rules decide over the {@link UploadCommand.Config#ruleScope(ActionScope)
	 *        inputs and the value of the trigger}.
	 */
	public ViewUploadCommandModel(ViewContext context, UploadCommand command, UploadCommand.Config config,
			List<ViewChannel> inputChannels, ActionScope trigger, ViewExecutabilityRule rule) {
		super(context, command, config, inputChannels, trigger, rule, null);
		_uploadCommand = command;
		_triggered = trigger.defaultName() != null;
	}

	@Override
	public String getAccept() {
		return _uploadCommand.getAccept();
	}

	@Override
	public boolean isMultiple() {
		return _uploadCommand.isMultiple();
	}

	@Override
	public boolean isDrop() {
		return _uploadCommand.isDrop();
	}

	/**
	 * Asks the user for the files, and processes those picked for the given values of the trigger.
	 */
	@Override
	protected void runCommand(Object input, Map<String, ?> parameterValues) {
		boolean displayed = isAttached();
		Supplier<Object> main = _triggered ? () -> DeletedObjects.withoutDeleted(input) : this::resolveInput;
		FileRequest.open(getContext(), FileChooserDisplay.of(this), (files, onSettled) -> {
			if (displayed && !isAttached()) {
				throw new TopLogicException(I18NConstants.ERROR_UPLOAD_NOT_DISPLAYED);
			}
			processFiles(main, parameterValues, files, onSettled);
		});
		// Processing the files is what counts, not asking for them.
		CommandRun.current().dismiss();
	}

	@Override
	public void uploadFiles(ReactContext context, List<BinaryData> files) {
		uploadFiles(context, files, () -> {
			// Nothing to follow.
		});
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * Before the first file is processed, the rules decide once more over the same arguments as for
	 * the {@link #getExecutableState() state of the button}: the current values of the inputs, no
	 * file yet.
	 * </p>
	 *
	 * <p>
	 * The files are processed one after the other, and a file that is not {@link #getAccept()
	 * accepted} or whose processing fails is reported on its own. The actions run in
	 * {@link #getContext() the context the model was created with}, not in the given one, which is
	 * also where failures are reported.
	 * </p>
	 *
	 * @throws TopLogicException
	 *         The {@link CommandErrors#notExecutable(ExecutableState) refusal}, if the rules reject
	 *         the current input. Also if several files are given to a command that does not accept
	 *         {@link #isMultiple() multiple} files; none of them is processed then.
	 */
	@Override
	public void uploadFiles(ReactContext context, List<BinaryData> files, Runnable onSettled) {
		processFiles(this::resolveInput, Map.of(), files, onSettled);
	}

	/**
	 * Processes the files, if the rules accept the current input.
	 *
	 * @param main
	 *        The value of the trigger, the first input without one; asked for the rules and for each
	 *        file.
	 * @param parameterValues
	 *        The further values the trigger supplies, by name.
	 */
	private void processFiles(Supplier<Object> main, Map<String, ?> parameterValues, List<BinaryData> files,
			Runnable onSettled) {
		measured(() -> checkedProcessFiles(main, parameterValues, files, onSettled));
	}

	private void checkedProcessFiles(Supplier<Object> main, Map<String, ?> parameterValues, List<BinaryData> files,
			Runnable onSettled) {
		ExecutableState state = executability(main.get(), parameterValues);
		if (!state.isExecutable()) {
			throw CommandErrors.notExecutable(state);
		}
		String fileArgument = _uploadCommand.getArguments().mainName();
		_uploadCommand.processFiles(getContext(), files,
			file -> arguments(main.get(), withFile(parameterValues, fileArgument, file)), onSettled);
	}

	private static Map<String, Object> withFile(Map<String, ?> parameterValues, String fileArgument,
			BinaryData file) {
		Map<String, Object> result = new HashMap<>(parameterValues);
		result.put(fileArgument, file);
		return result;
	}
}
