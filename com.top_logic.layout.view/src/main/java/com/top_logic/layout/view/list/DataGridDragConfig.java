/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.list;

import com.top_logic.layout.view.channel.Supplies;
import java.util.List;

import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.layout.view.command.ViewExecutabilityRule;
import com.top_logic.layout.view.dnd.DragConfig;

/**
 * Configuration of the {@code <drag>} of a {@link DataGridElement}: that its cards may be
 * dragged, the {@link #getKind() kind} of such a drag, and when they may be dragged.
 *
 * <p>
 * The {@link #getExecutability() executability} rules decide for the grid as a whole over the
 * values of the {@link #getInputs() inputs}, and are followed live: while they refuse, no card
 * can be dragged. The {@link #getCardExecutability() card executability} rules decide for each card
 * separately, with the card's object as the value they decide over beside the inputs.
 * </p>
 */
public interface DataGridDragConfig extends DragConfig {

	/** Configuration name for {@link #getCardExecutability()}. */
	String CARD_EXECUTABILITY = "card-executability";

	/**
	 * Rules deciding which cards may be dragged, each card's object being the value they decide
	 * over.
	 *
	 * <p>
	 * A script rule sees the card's object as the variable
	 * {@value ElementAsConfig#DEFAULT_ELEMENT_AS}, or by the name the grid gives it with
	 * {@value ElementAsConfig#ELEMENT_AS}, beside the {@link #getInputs() inputs}.
	 * </p>
	 *
	 * <p>
	 * A card the rules refuse offers no drag. Empty (default) lets every card be dragged while the
	 * grid-wide {@link #getExecutability() executability} allows dragging at all.
	 * </p>
	 */
	@Name(CARD_EXECUTABILITY)
	@Supplies(value = ElementAsConfig.DEFAULT_ELEMENT_AS, renamedBy = ElementAsConfig.ELEMENT_AS)
	@EntryTag(RULE)
	List<PolymorphicConfiguration<? extends ViewExecutabilityRule>> getCardExecutability();

}
