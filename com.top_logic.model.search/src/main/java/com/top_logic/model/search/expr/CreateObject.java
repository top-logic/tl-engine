/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.impl.TransientObjectFactory;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.config.operations.AbstractSimpleMethodBuilder;
import com.top_logic.model.search.expr.config.operations.ArgumentDescriptor;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * {@link SearchExpression} creating a new object of a given {@link TLClass} type.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class CreateObject extends AbstractObjectCreation {

	/**
	 * Creates a {@link CreateObject}.
	 * @param args
	 *        The optional create context (at most a single argument).
	 */
	CreateObject(String name, SearchExpression[] args, boolean usesSecurity) {
		super(name, args, usesSecurity);
	}

	@Override
	public GenericMethod copy(SearchExpression[] arguments) {
		return new CreateObject(getName(), arguments, usesSecurity());
	}

	@Override
	protected Object eval(Object[] arguments, EvalContext definitions) {
		TLClass type = (TLClass) asStructuredTypeNonNull(arguments[0], getArguments()[0]);
		TLObject context = asTLObject(arguments[1]);
		boolean transientObject = transientObject(type, arguments[2]);
		if (transientObject) {
			return TransientObjectFactory.INSTANCE.createObject(type, context);
		} else {
			if (usesSecurity()) {
				if (!ModelAccessRights.getInstance().isAllowedCreate(TLContext.currentUser(), type, context)) {
					throw new TopLogicException(I18NConstants.CREATE_PERMISSION_DENIED__TYPE.fill(type));
				}
			}
			return ModelService.getInstance().getFactory().createObject(type, context);
		}
	}

	/**
	 * Whether the new object of the given type is transient.
	 *
	 * <p>
	 * Without a value given for the argument {@code transient}, an object of a transient type is
	 * transient, an object of a persistent type persistent. A transient type has no persistent
	 * objects, so a request for one is rejected.
	 * </p>
	 *
	 * @param type
	 *        The type of the new object.
	 * @param transientArg
	 *        The value of the argument {@code transient}, <code>null</code> if not given.
	 */
	private boolean transientObject(TLClass type, Object transientArg) {
		if (transientArg == null) {
			return type.tTransient();
		}
		boolean transientObject = asBoolean(transientArg);
		if (!transientObject && type.tTransient()) {
			throw new TopLogicException(I18NConstants.ERROR_NO_PERSISTENT_OBJECT_OF_TRANSIENT_TYPE__TYPE.fill(type));
		}
		return transientObject;
	}

	/**
	 * Builder creating a {@link CreateObject} expression.
	 */
	public static class Builder extends AbstractSimpleMethodBuilder<CreateObject> {
		private static final ArgumentDescriptor DESCRIPTOR = ArgumentDescriptor.builder()
			.mandatory("type")
			.optional("context")
			.optional("transient")
			.build();

		/**
		 * Creates a {@link Builder}.
		 */
		public Builder(InstantiationContext context, Config<?> config) {
			super(context, config);
		}

		@Override
		public CreateObject build(Expr expr, SearchExpression[] args)
				throws ConfigurationException {
			return new CreateObject(getName(), args, true);
		}

		@Override
		public ArgumentDescriptor descriptor() {
			return DESCRIPTOR;
		}

	}

}
