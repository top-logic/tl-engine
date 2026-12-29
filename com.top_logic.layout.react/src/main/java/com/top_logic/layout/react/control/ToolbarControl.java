/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import jakarta.servlet.http.Part;

import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.react.UploadHandler;
import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.react.control.dnd.DropSupport;
import com.top_logic.layout.react.control.dnd.DropTarget;
import com.top_logic.layout.react.control.dnd.DropUploadArguments;
import com.top_logic.layout.react.control.dnd.FileDropProbeArguments;
import com.top_logic.layout.react.control.dnd.FileDropSurface;
import com.top_logic.layout.react.control.upload.UploadArguments;
import com.top_logic.layout.react.state.WindowState;
import com.top_logic.tool.execution.ExecutableState;

import de.haumacher.msgbuf.data.DataObject;

/**
 * Base class for {@link ReactControl}s that support toolbar buttons in their header area.
 *
 * <p>
 * Provides a managed list of toolbar button controls with add/remove operations that automatically
 * synchronize the {@code toolbarButtons} state key. Since the buttons live in that state, the
 * inherited lifecycle covers them: they are attached, detached and disposed with the control.
 * </p>
 */
public abstract class ToolbarControl extends ReactControl implements UploadHandler {

	private final List<ReactControl> _toolbarButtons = new ArrayList<>();

	private final FileDropSurface _fileDrops;

	/**
	 * Creates a new {@link ToolbarControl}.
	 *
	 * @param context
	 *        The React context.
	 * @param controlId
	 *        Optional fixed control ID, or {@code null} for auto-allocation.
	 * @param reactModule
	 *        The React component name.
	 */
	protected ToolbarControl(com.top_logic.layout.react.ReactContext context, String controlId, String reactModule) {
		super(context, controlId, reactModule);
		_fileDrops = new FileDropSurface(this, context, this::putState);
		putState(WindowState.TOOLBAR_BUTTONS__PROP, _toolbarButtons);
	}

	/**
	 * Adds a toolbar button.
	 */
	public void addToolbarButton(ReactControl button) {
		_toolbarButtons.add(button);
		putState(WindowState.TOOLBAR_BUTTONS__PROP, _toolbarButtons);
		if (isAttached()) {
			button.attach();
		}
	}

	/**
	 * Removes a toolbar button.
	 *
	 * @return {@code true} if the button was found and removed.
	 */
	public boolean removeToolbarButton(ReactControl button) {
		boolean removed = _toolbarButtons.remove(button);
		if (removed) {
			putState(WindowState.TOOLBAR_BUTTONS__PROP, _toolbarButtons);
			button.cleanupTree();
		}
		return removed;
	}

	/**
	 * Sets what is done with files dropped from outside the browser anywhere on this control.
	 *
	 * @param dropTarget
	 *        The declared drops, tried before the {@link #setDropCommands(Supplier) commands};
	 *        {@code null} for none. Only its {@link DropTarget#fileDrops() drops of files} on the
	 *        control as a whole apply.
	 */
	public void setDropTarget(DropTarget dropTarget) {
		_fileDrops.setDeclared(dropTarget);
	}

	/**
	 * Sets the commands this control carries, of which those
	 * {@link com.top_logic.layout.react.control.button.UploadCommandModel#isDrop() taking dropped
	 * files} process files dropped anywhere on this control.
	 *
	 * @param commands
	 *        Supplies the current commands in their order; when they change,
	 *        {@link #refreshDropTarget()} is to be called.
	 */
	public void setDropCommands(Supplier<? extends Collection<? extends CommandModel>> commands) {
		_fileDrops.setCommands(commands);
	}

	/**
	 * Announces to the client which files this control currently accepts.
	 */
	public void refreshDropTarget() {
		_fileDrops.refresh();
	}

	/**
	 * Answers whether files hovering this control from outside the browser would be accepted.
	 */
	@ReactCommandHandler(value = DropSupport.CMD_FILE_DROP_PROBE, technical = true)
	void handleFileDropProbe(FileDropProbeArguments args) {
		_fileDrops.probe(args);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * Applies a drop of files made on this control.
	 * </p>
	 */
	@Override
	public DataObject handleUpload(DisplayContext context, Collection<Part> parts) {
		_fileDrops.upload(parts);
		return null;
	}

	@Override
	public Class<? extends UploadArguments> uploadArgumentsType() {
		return DropUploadArguments.class;
	}

	@Override
	public ExecutableState scriptingCommandState(String command) {
		if (UploadArguments.COMMAND_NAME.equals(command)) {
			return _fileDrops.uploadState();
		}
		return super.scriptingCommandState(command);
	}

	@Override
	protected void onCleanup() {
		_fileDrops.cleanup();
		super.onCleanup();
	}

	@Override
	protected Set<String> scriptingPresentationKeys() {
		return presentationKeys(super.scriptingPresentationKeys(), DropSupport.FILE_DROP_VERDICTS);
	}

}
