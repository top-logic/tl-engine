/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.command;

import java.util.List;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.button.UploadCommandModel;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.layout.view.ViewContext;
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
 * Like every {@link ViewCommandModel}, the model runs the actions in the context it was created
 * with, wherever its button is shown.
 * </p>
 */
public class ViewUploadCommandModel extends ViewCommandModel implements UploadCommandModel {

	private final UploadCommand _uploadCommand;

	/**
	 * Creates a new {@link ViewUploadCommandModel}.
	 *
	 * @param context
	 *        The context the actions run in.
	 */
	public ViewUploadCommandModel(ViewContext context, UploadCommand command, UploadCommand.Config config,
			ViewChannel inputChannel, ViewExecutabilityRule rule) {
		this(context, command, config, inputChannel == null ? List.of() : List.of(inputChannel), rule);
	}

	/**
	 * Creates a new {@link ViewUploadCommandModel} for a command reading the given input channels.
	 *
	 * <p>
	 * The uploaded file is the value the trigger supplies: the actions run with each file in turn.
	 * The rules decide before any file exists, over the arguments with the file being {@code null}.
	 * </p>
	 *
	 * @param context
	 *        The context the actions run in.
	 * @param inputChannels
	 *        The channels of the {@link UploadCommand.Config#getInputs() inputs}, in their order.
	 * @param rule
	 *        The rule of the command, built by
	 *        {@link ViewExecutabilityRules#build(ViewCommand.Config, String, ViewContext)}, so that
	 *        its configured rules decide over the {@link UploadCommand.Config#ruleScope(ActionScope)
	 *        inputs}.
	 */
	public ViewUploadCommandModel(ViewContext context, UploadCommand command, UploadCommand.Config config,
			List<ViewChannel> inputChannels, ViewExecutabilityRule rule) {
		super(context, command, config, inputChannels, command.getArguments().getTrigger(), rule, null);
		_uploadCommand = command;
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
		ExecutableState state = executability(resolveInput());
		if (!state.isExecutable()) {
			throw CommandErrors.notExecutable(state);
		}
		ResKey countRefusal = UploadSupport.checkCount(isMultiple(), files.size());
		if (countRefusal != null) {
			throw new TopLogicException(countRefusal);
		}
		UploadSequence.run(getContext(), files, this::processing, onSettled);
	}

	/**
	 * How the given file is processed.
	 *
	 * @throws TopLogicException
	 *         If the file is not of an {@link #getAccept() accepted type}.
	 */
	private UploadSequence.Processing processing(BinaryData file) {
		ResKey refusal = UploadSupport.checkAccepted(getAccept(), file);
		if (refusal != null) {
			throw new TopLogicException(refusal);
		}
		return new UploadSequence.Processing(_uploadCommand.getActions(),
			_uploadCommand.getArguments().arguments(file, inputValues()), _uploadCommand.getChainTone());
	}
}
