/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.impl;

import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.container.ConfigPart;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.layout.form.component.Editor;
import com.top_logic.layout.form.values.edit.annotation.PropertyEditor;
import com.top_logic.layout.form.values.edit.editor.PlainEditor;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.search.ui.ScriptContextVariables;
import com.top_logic.model.search.ui.TLScriptPropertyEditor;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link ServiceMethodBuilder} that can be parameterized with a TL-Script expression to execute
 * upon request.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@TagName("method-by-expression")
public class ServiceMethodBuilderByExpression extends AbstractConfiguredInstance<ServiceMethodBuilderByExpression.Config>
		implements ServiceMethodBuilder {

	/**
	 * Configuration options for {@link ServiceMethodBuilderByExpression}.
	 */
	@DisplayOrder({
		Config.OPERATION,
		Config.TRANSACTION,
		Config.WITHOUT_SECURITY,
	})
	@TagName("method-by-expression")
	public interface Config extends PolymorphicConfiguration<ServiceMethodBuilderByExpression>, ConfigPart {

		/**
		 * @see #getOperation()
		 */
		String OPERATION = "operation";

		/**
		 * @see #isTransaction()
		 */
		String TRANSACTION = "transaction";

		/**
		 * @see #isWithoutSecurity()
		 */
		String WITHOUT_SECURITY = "without-security";

		/**
		 * The operation to execute upon request.
		 * 
		 * <p>
		 * The expression has access to the implicit parameters defined for this service method.
		 * </p>
		 * 
		 * <p>
		 * The script is expected to return a JSON-serializable object if the request is successful.
		 * </p>
		 * 
		 * <p>
		 * Alternatively, a response object can be created and returned. This response object then
		 * defines the status code and the content of the response. Such a response object can be
		 * created using the <i>response</i> function.
		 * </p>
		 * 
		 * @implNote Note that {@link PlainEditor} instead of the default {@link Editor} for
		 *           {@link Expr} ({@link TLScriptPropertyEditor}) is used here to avoid checking
		 *           the expression for validity: When executing the query it is enhanced by adding
		 *           the defined parameters. These parameters are not available at input time.
		 */
		@ScriptContextVariables(OperationParameterVariables.class)
		@Name(OPERATION)
		@Mandatory
		@PropertyEditor(PlainEditor.class)
		Expr getOperation();

		/**
		 * Setter for {@link #getOperation()}.
		 */
		void setOperation(Expr operation);

		/**
		 * Whether {@link #getOperation()} should be executed in a transaction context.
		 */
		@Name(TRANSACTION)
		boolean isTransaction();

		/**
		 * Whether {@link #getOperation()} is executed without checking the access rights of the
		 * calling user.
		 *
		 * <p>
		 * By default, the operation is executed with the rights of the authenticated user: it only
		 * finds objects the user may discover, reads only attributes the user may read, changes
		 * only what the user may write, and its result is filtered for the objects the user may
		 * discover.
		 * </p>
		 *
		 * <p>
		 * If set, none of these checks is applied. The operation is still executed in the context
		 * of the authenticated user, and it is responsible for checking the access rights itself,
		 * e.g. with the functions <code>canRead</code>, <code>canWrite</code>,
		 * <code>canReadAttribute</code> and <code>filterSecurity</code>. If the check can be
		 * expressed as an operation the user must hold on an object computed from the arguments,
		 * call a privileged TL-Script function instead of switching off the security of the whole
		 * operation.
		 * </p>
		 *
		 * <p>
		 * A request without authenticated user is always executed in the system context.
		 * </p>
		 */
		@Name(WITHOUT_SECURITY)
		boolean isWithoutSecurity();

		/**
		 * Setter for {@link #isWithoutSecurity()}.
		 */
		void setWithoutSecurity(boolean value);
	}

	/**
	 * Creates a {@link ServiceMethodBuilderByExpression} from configuration.
	 * 
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public ServiceMethodBuilderByExpression(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	public ServiceMethod build(String path, List<String> parameters) {
		QueryExecutor operation;
		try {
			operation = QueryExecutor.compile(getConfig().getOperation(), parameters);
		} catch (RuntimeException ex) {
			throw new TopLogicException(
				I18NConstants.ERROR_COMPILING_EXPRESSION__PATH_PARAMETERS.fill(path, parameters), ex);
		}
		if (getConfig().isWithoutSecurity()) {
			operation.disableSecurity();
		}
		boolean transaction = getConfig().isTransaction();

		return new ServiceMethodByExpression(path, parameters, transaction, operation);
	}

}
