/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.ConfigurationError;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.view.command.Continuation;
import com.top_logic.layout.view.command.DevelopmentOnly;
import com.top_logic.layout.view.command.InterruptibleViewAction;
import com.top_logic.layout.view.command.ViewExecutabilityRule;
import com.top_logic.model.TLClass;
import com.top_logic.model.util.TLModelPartRef;

/**
 * Writes all instances of a type to a file in the data folder of the application's source tree.
 *
 * <p>
 * A command running this action is not available in a production install. The outcome is reported to
 * the user. When the file could not be written, the actions after this one do not run.
 * </p>
 *
 * @see DevelopmentOnly
 * @see DataFolderInstances#exportInstances(TLClass)
 * @see ImportFromDataFolderAction
 */
public class ExportToDataFolderAction extends InterruptibleViewAction {

	/**
	 * Configuration for {@link ExportToDataFolderAction}.
	 */
	public interface Config extends PolymorphicConfiguration<ExportToDataFolderAction> {

		/** Configuration name for {@link #getType()}. */
		String TYPE = "type";

		/** Configuration name for {@link #getFileName()}. */
		String FILE_NAME = "file-name";

		@Override
		@ClassDefault(ExportToDataFolderAction.class)
		Class<? extends ExportToDataFolderAction> getImplementationClass();

		/**
		 * The type whose instances are written, e.g. <code>tl.ai.core:Agent</code>.
		 */
		@Name(TYPE)
		@Mandatory
		TLModelPartRef getType();

		/**
		 * Name of the file in <code>WEB-INF/data/</code>, e.g. <code>agents.objects.xml</code>.
		 */
		@Name(FILE_NAME)
		@Mandatory
		String getFileName();
	}

	private final TLModelPartRef _type;

	private final DataFolderInstances _instances;

	/**
	 * Creates a new {@link ExportToDataFolderAction} from configuration.
	 */
	@CalledByReflection
	public ExportToDataFolderAction(InstantiationContext context, Config config) {
		_type = config.getType();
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
		TLClass type = resolveType();
		if (_instances.exportInstances(type)) {
			continuation.resume(input);
		} else {
			continuation.abort();
		}
	}

	private TLClass resolveType() {
		try {
			return _type.resolveClass();
		} catch (ConfigurationException ex) {
			throw new ConfigurationError("Cannot resolve the type to export: " + _type.qualifiedName(), ex);
		}
	}

	/**
	 * Tells the user the outcome.
	 */
	@Override
	public boolean changesViewState() {
		return true;
	}

}
