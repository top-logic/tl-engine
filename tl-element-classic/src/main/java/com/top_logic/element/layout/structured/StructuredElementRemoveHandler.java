/*
 * SPDX-FileCopyrightText: 2001 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.structured;

import java.util.List;
import java.util.Map;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.config.annotation.defaults.ItemDefault;
import com.top_logic.element.structured.StructuredElement;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.db2.DeleteChecker;
import com.top_logic.layout.form.component.AbstractDeleteCommandHandler;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.tool.boundsec.CommandGroupReference;
import com.top_logic.tool.boundsec.confirm.CommandConfirmation;
import com.top_logic.tool.boundsec.confirm.DefaultDeleteConfirmation;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.util.error.TopLogicException;

/**
 * Handler for removing an element.
 * 
 * The remove will only be performed, if the removing is allowed by the
 * element itself and by the delete constraints of its type.
 * 
 * @implNote The check is {@link DeleteChecker#checkAll()}.
 *
 * @author     <a href="mailto:mga@top-logic.com">Michael Gänsler</a>
 */
public class StructuredElementRemoveHandler extends AbstractDeleteCommandHandler {

	/** Config interface for {@link StructuredElementRemoveHandler}. */
	public interface Config extends AbstractDeleteCommandHandler.Config {

		@Override
		@ItemDefault(DefaultDeleteConfirmation.class)
		PolymorphicConfiguration<? extends CommandConfirmation> getConfirmation();

		@Override
		@FormattedDefault(SimpleBoundCommandGroup.DELETE_NAME)
		CommandGroupReference getGroup();

	}

    /** The unique ID of this handler. */
    public static final String COMMAND = "elementRemove";

    public StructuredElementRemoveHandler(InstantiationContext context, Config config) {
		super(context, config);
    }

    @Override
	protected void deleteObject(LayoutComponent component, Object model,
			Map<String, Object> arguments) {
		checkStructuredElement(model);

		StructuredElement element = (StructuredElement) model;
		new DeleteChecker(List.of(element)).checkAll();

		element.tDelete();
	}

	@Override
	protected void deleteObjects(LayoutComponent component, Iterable<?> elements, Map<String, Object> arguments) {
		elements.forEach(this::checkStructuredElement);

		@SuppressWarnings("unchecked")
		Iterable<? extends StructuredElement> items = (Iterable<? extends StructuredElement>) elements;
		new DeleteChecker(items).checkAll();

		KBUtils.deleteAll(items);
	}

	private void checkStructuredElement(Object model) {
		if (!(model instanceof StructuredElement)) {
			throw new TopLogicException(I18NConstants.ERROR_NOT_A_STRUCTURED_ELEMENT__ELEMENT.fill(model));
        }
	}

}
