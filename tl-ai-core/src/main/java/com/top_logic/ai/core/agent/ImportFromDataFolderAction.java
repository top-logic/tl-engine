/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.button.ButtonTone;
import com.top_logic.layout.view.command.Continuation;
import com.top_logic.layout.view.command.DevelopmentOnly;
import com.top_logic.layout.view.command.InterruptibleViewAction;
import com.top_logic.layout.view.command.ViewExecutabilityRule;

/**
 * Replaces objects of the application by the ones a file in its data folder holds. What was edited
 * in the application is discarded.
 *
 * <p>
 * A replaced object is deleted and created anew, so a command running this action also clears the
 * channels holding such an object. The command is not available in a production install. The outcome
 * is reported to the user. When nothing was imported, the actions after this one do not run.
 * </p>
 *
 * @see DevelopmentOnly
 * @see DataFolderInstances#importInstances()
 * @see ExportToDataFolderAction
 */
public class ImportFromDataFolderAction extends InterruptibleViewAction {

	/**
	 * Configuration for {@link ImportFromDataFolderAction}.
	 */
	public interface Config extends PolymorphicConfiguration<ImportFromDataFolderAction> {

		/** Configuration name for {@link #getFileName()}. */
		String FILE_NAME = "file-name";

		@Override
		@ClassDefault(ImportFromDataFolderAction.class)
		Class<? extends ImportFromDataFolderAction> getImplementationClass();

		/**
		 * Name of the file in <code>WEB-INF/data/</code>, e.g. <code>agents.objects.xml</code>.
		 */
		@Name(FILE_NAME)
		@Mandatory
		String getFileName();
	}

	private final DataFolderInstances _instances;

	/**
	 * Creates a new {@link ImportFromDataFolderAction} from configuration.
	 */
	@CalledByReflection
	public ImportFromDataFolderAction(InstantiationContext context, Config config) {
		_instances = new DataFolderInstances(config.getFileName());
	}

	/**
	 * Offers the command during development only.
	 */
	@Override
	public ViewExecutabilityRule getIntrinsicRule() {
		return DevelopmentOnly.INSTANCE;
	}

	@Override
	public void execute(ReactContext context, Object input, Continuation continuation) {
		if (_instances.importInstances()) {
			continuation.resume(input);
		} else {
			continuation.abort();
		}
	}

	/**
	 * The import discards edited objects.
	 */
	@Override
	public ButtonTone getTone() {
		return ButtonTone.DANGER;
	}

	/**
	 * Tells the user the outcome.
	 */
	@Override
	public boolean changesViewState() {
		return true;
	}

}
