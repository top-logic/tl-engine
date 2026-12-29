/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.dnd;

import java.util.Collection;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

import jakarta.servlet.http.Part;

import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.button.UploadCommandModel;
import com.top_logic.tool.execution.ExecutableState;

/**
 * Makes a control a surface files can be dropped on from outside the browser: for the drops declared
 * for the control, and for the {@link UploadCommandModel#isDrop() upload commands taking dropped
 * files} it carries.
 *
 * <p>
 * The control creates one {@link FileDropSurface}, hands it what its state is set with, and passes on
 * the command {@link DropSupport#CMD_FILE_DROP_PROBE} to {@link #probe(FileDropProbeArguments)}, an
 * upload to {@link #upload(Collection)}, and its disposal to {@link #cleanup()}. Its client
 * component uses the hook {@code useFileDrop}.
 * </p>
 *
 * <p>
 * The surface follows the state of the commands. A control that never has anything to offer gets no
 * state from its surface.
 * </p>
 *
 * @see UploadDropTarget
 */
public final class FileDropSurface {

	private final ReactContext _context;

	private final DropPlace.Resolver _places;

	private final BiConsumer<String, Object> _state;

	private final Function<? super UploadCommandModel, ExecutableState> _commandState;

	private final DropSupport _support;

	private DropTarget _declared;

	private Supplier<? extends Collection<? extends CommandModel>> _commands = List::of;

	/** The commands whose state is followed. */
	private List<UploadCommandModel> _followed = List.of();

	private final Runnable _commandListener = this::refresh;

	/** Whether the client was told of an offer, so that it has to learn of its end as well. */
	private boolean _announced;

	private boolean _disposed;

	/**
	 * Creates a {@link FileDropSurface} for a control taking files as a whole only.
	 *
	 * @see #FileDropSurface(ReactControl, ReactContext, BiConsumer, DropPlace.Resolver, Function)
	 */
	public FileDropSurface(ReactControl owner, ReactContext context, BiConsumer<String, Object> state) {
		this(owner, context, state, (itemKey, zone) -> ItemDropPlace.CONTROL, UploadDropTarget::offeredState);
	}

	/**
	 * Creates a {@link FileDropSurface}.
	 *
	 * @param owner
	 *        The control files are dropped on.
	 * @param context
	 *        The context the control was created in, which the commands are run in.
	 * @param state
	 *        Sets a value of the state of the control.
	 * @param places
	 *        Resolves an item of the control to the place of a drop.
	 * @param commandState
	 *        The state a command is currently offered in on the control.
	 */
	public FileDropSurface(ReactControl owner, ReactContext context, BiConsumer<String, Object> state,
			DropPlace.Resolver places, Function<? super UploadCommandModel, ExecutableState> commandState) {
		_context = context;
		_state = state;
		_places = places;
		_commandState = commandState;
		_support = new DropSupport(owner);
	}

	/**
	 * Sets the declared drops of the control, which are tried before the commands.
	 *
	 * @param declared
	 *        The declared drops, {@code null} for none.
	 */
	public void setDeclared(DropTarget declared) {
		_declared = declared;
		update();
	}

	/**
	 * Sets the commands the control carries.
	 *
	 * @param commands
	 *        Supplies the current commands in their order. When they change, the control calls
	 *        {@link #refresh()}.
	 */
	public void setCommands(Supplier<? extends Collection<? extends CommandModel>> commands) {
		_commands = commands;
		update();
	}

	private void update() {
		_support.setTarget(new UploadDropTarget(_context, _declared, _commands, _commandState));
		refresh();
	}

	/**
	 * Announces to the client what is currently offered.
	 *
	 * <p>
	 * To be called when the commands or the answers of the declared drops change. The client asks
	 * again for the files it is just dragging, also if the offer itself is the same as before.
	 * </p>
	 */
	public void refresh() {
		if (_disposed || _support.getTarget() == null) {
			return;
		}
		follow(UploadDropTarget.dropCommands(_commands.get()));
		boolean offers = !_support.getTarget().fileDrops().isEmpty();
		if (offers || _announced) {
			_announced = true;
			_support.fileTargetState().forEach(_state);
		}
	}

	private void follow(List<UploadCommandModel> commands) {
		if (commands.equals(_followed)) {
			return;
		}
		_followed.forEach(command -> command.removeStateChangeListener(_commandListener));
		_followed = commands;
		_followed.forEach(command -> command.addStateChangeListener(_commandListener));
	}

	/**
	 * Answers whether files hovering the control would be accepted.
	 *
	 * @see DropSupport#probeFiles(FileDropProbeArguments, DropPlace.Resolver)
	 */
	public void probe(FileDropProbeArguments args) {
		_state.accept(DropSupport.FILE_DROP_VERDICTS, _support.probeFiles(args, _places));
	}

	/**
	 * Whether files can currently be dropped on the control.
	 *
	 * @see DropSupport#uploadState()
	 */
	public ExecutableState uploadState() {
		return _support.uploadState();
	}

	/**
	 * Applies the upload of files dropped on the control.
	 *
	 * @see DropSupport#upload(Collection, DropPlace.Resolver)
	 */
	public void upload(Collection<Part> parts) {
		_support.upload(parts, _places);
	}

	/**
	 * Stops following the commands, when the control is disposed.
	 */
	public void cleanup() {
		_disposed = true;
		follow(List.of());
	}

}
