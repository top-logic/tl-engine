/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.classic.agent;

import java.util.Map;

import com.top_logic.ai.core.agent.DataFolderInstances;
import com.top_logic.ai.core.agent.NameBasedInstanceResolver;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.component.Selectable;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.tool.boundsec.AbstractCommandHandler;
import com.top_logic.tool.boundsec.HandlerResult;

/**
 * Command handler that re-imports an {@code *.objects.xml} file from
 * <code>WEB-INF/data/</code> into the running knowledge base, discarding any runtime edits to
 * the affected instances and restoring the values committed in the source tree.
 *
 * <p>
 * This is the inverse of {@link ExportToDataFolderCommand}: where the export button writes
 * runtime state back to the XML file in the dev workspace, this command takes the XML file
 * the dev workspace currently holds and pushes it back into the persistent store, in place,
 * without requiring a server restart.
 * </p>
 *
 * <p>
 * Upsert semantics depend on the resolver declared in the &lt;resolvers&gt; block of the XML
 * file. With {@link NameBasedInstanceResolver}, an existing instance with the same
 * {@code name} is deleted and re-created from the XML, making the file the authoritative
 * source of truth.
 * </p>
 *
 * <p>
 * A restart after the import does not import the file a second time.
 * </p>
 *
 * @see DataFolderInstances#importInstances()
 */
public class ImportFromDataFolderCommand extends AbstractCommandHandler {

	/**
	 * Configuration options for {@link ImportFromDataFolderCommand}.
	 */
	public interface Config extends AbstractCommandHandler.Config {

		/**
		 * Source file name within {@code WEB-INF/data/}, e.g. {@code agents.objects.xml}.
		 */
		@Mandatory
		String getFileName();
	}

	/**
	 * Creates a new {@link ImportFromDataFolderCommand}.
	 */
	public ImportFromDataFolderCommand(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	public HandlerResult handleCommand(DisplayContext displayContext, LayoutComponent component, Object model,
			Map<String, Object> someArguments) {
		Config config = (Config) getConfig();
		if (new DataFolderInstances(config.getFileName()).importInstances()) {
			// The import deletes and recreates every matched instance, so any object the component
			// still points at (the current selection / open detail form) is now a deleted object.
			// Rendering such a selection trips over DeletedObjectAccess and makes a successful
			// import look broken. Clear the selection and rebuild the table model from the freshly
			// imported instances.
			refreshAfterImport(component);
		}
		return HandlerResult.DEFAULT_RESULT;
	}

	/**
	 * Drops the component selection and invalidates its model after an import, so the editor never
	 * keeps a deleted object selected.
	 */
	private static void refreshAfterImport(LayoutComponent component) {
		if (component instanceof Selectable) {
			((Selectable) component).clearSelection();
		}
		component.invalidate();
	}
}
