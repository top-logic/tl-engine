/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.classic.execution.layout;

import java.util.Map;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.event.infoservice.InfoService;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.ai.core.activity.RunCancellation;
import com.top_logic.ai.core.execution.model.AgentExecution;
import com.top_logic.tool.boundsec.CommandGroupReference;
import com.top_logic.tool.boundsec.conditional.CommandStep;
import com.top_logic.tool.boundsec.conditional.Failure;
import com.top_logic.tool.boundsec.conditional.PreconditionCommandHandler;
import com.top_logic.tool.boundsec.conditional.Success;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;

/**
 * Requests cancellation of the selected {@link AgentExecution}.
 *
 * <p>
 * When the command is offered, who may execute it and what it reports is decided by
 * {@link RunCancellation}.
 * </p>
 *
 * @see RunCancellation
 */
public class RequestCancelCommand extends PreconditionCommandHandler {

	/**
	 * Configuration options for {@link RequestCancelCommand}.
	 */
	public interface Config extends PreconditionCommandHandler.Config {

		@Override
		@FormattedDefault("css:fa-solid fa-ban")
		ThemeImage getImage();

		@Override
		@FormattedDefault(SimpleBoundCommandGroup.WRITE_NAME)
		CommandGroupReference getGroup();

		@Override
		@FormattedDefault("class.com.top_logic.ai.core.activity.I18NConstants.REQUEST_CANCEL")
		ResKey getResourceKey();
	}

	/**
	 * Creates a {@link RequestCancelCommand} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public RequestCancelCommand(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	protected CommandStep prepare(LayoutComponent component, Object model, Map<String, Object> arguments) {
		ResKey obstacle = RunCancellation.obstacle(model);
		if (obstacle != null) {
			return new Failure(obstacle);
		}
		return Success.toSuccess(context -> InfoService.showInfo(RunCancellation.request(model)));
	}
}
