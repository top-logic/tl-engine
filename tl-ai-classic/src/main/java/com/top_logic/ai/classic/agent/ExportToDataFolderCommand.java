/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.classic.agent;

import java.util.Map;

import com.top_logic.ai.core.agent.DataFolderInstances;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.layout.DisplayContext;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.model.TLClass;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.AbstractCommandHandler;
import com.top_logic.tool.boundsec.HandlerResult;

/**
 * Command handler that exports all instances of a configured TL type to an XML file in the
 * application's <code>WEB-INF/data/</code> folder.
 *
 * <p>
 * This is intended for development workflows where persistent object definitions need to be
 * exported back into the source tree.
 * </p>
 *
 * @see DataFolderInstances#exportInstances(TLClass)
 */
public class ExportToDataFolderCommand extends AbstractCommandHandler {

	/**
	 * Configuration options for {@link ExportToDataFolderCommand}.
	 */
	public interface Config extends AbstractCommandHandler.Config {

		/**
		 * Qualified TL type name in the form <code>module:type</code>, e.g.
		 * <code>tl.ai.core:Agent</code>.
		 */
		@Mandatory
		String getTypeName();

		/**
		 * Output file name, e.g. <code>agents.objects.xml</code>.
		 */
		@Mandatory
		String getFileName();
	}

	/**
	 * Creates a new {@link ExportToDataFolderCommand}.
	 */
	public ExportToDataFolderCommand(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	public HandlerResult handleCommand(DisplayContext displayContext, LayoutComponent component, Object model,
			Map<String, Object> someArguments) {
		Config config = (Config) getConfig();
		TLClass type = (TLClass) TLModelUtil.findType(config.getTypeName());
		new DataFolderInstances(config.getFileName()).exportInstances(type);
		return HandlerResult.DEFAULT_RESULT;
	}
}
