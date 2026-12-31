/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.react.flow.server.ui;

import com.top_logic.basic.config.annotation.Abstract;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.layout.view.channel.WithParameters;
import com.top_logic.layout.view.dnd.DropOperationConfig;

/**
 * Common configuration of the drops of a {@link FlowDiagramElement}: what the drop is made on, and the
 * further values it receives from there.
 *
 * <p>
 * The {@link #getParameters() parameters} name values the script building the diagram attaches to a
 * drop region ({@code reactFlowDropRegion}) in its {@code arguments}. The refusal function, the rules
 * over the target and the actions see them as variables; for a drop made anywhere else, they have no
 * value.
 * </p>
 *
 * @see FlowDropConfig
 * @see FlowFileDropConfig
 */
@Abstract
public interface FlowDropOperationConfig extends DropOperationConfig, WithParameters {

	/** Configuration name for {@link #getTarget()}. */
	String TARGET = "target";

	/**
	 * Whether the diagram as a whole or a single node is the target of this drop.
	 */
	@Name(TARGET)
	FlowDropTargetMode getTarget();

}
