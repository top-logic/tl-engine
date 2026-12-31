/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.stream;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Abstract;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.constraint.annotation.RegexpConstraint;
import com.top_logic.basic.config.container.ConfigPart;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.json.JSON.ParseException;
import com.top_logic.layout.form.values.edit.annotation.Code;
import com.top_logic.layout.form.values.edit.annotation.CodeLanguage;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.model.search.ui.ScriptContextVariables;
import com.top_logic.service.openapi.common.document.Described;
import com.top_logic.service.openapi.server.impl.OperationParameterVariables;
import com.top_logic.util.error.TopLogicException;

/**
 * Source of the events of one name in an {@link EventStreamMethod event stream}.
 *
 * @param <C>
 *        The configuration.
 */
public abstract class EventSource<C extends EventSource.Config<?>> extends AbstractConfiguredInstance<C> {

	/**
	 * Configuration options for {@link EventSource}.
	 */
	@Abstract
	public interface Config<I extends EventSource<?>> extends PolymorphicConfiguration<I>, Described, ConfigPart {

		/** @see #getName() */
		String NAME = "name";

		/** Pattern of a valid {@link #getName() name}: short and without control characters. */
		String NAME_PATTERN = "[^\\p{Cntrl}\\p{Zl}\\p{Zp}]{1,100}";

		/** @see #getContent() */
		String CONTENT = "content";

		/** @see #getSchema() */
		String SCHEMA = "schema";

		/** @see #getExample() */
		String EXAMPLE = "example";

		/**
		 * The name of the event, by which a client distinguishes the events of the stream.
		 *
		 * <p>
		 * The name must be unique in the stream. The name <code>reset</code> is reserved for the event
		 * that tells the client to load its data again.
		 * </p>
		 */
		@Name(NAME)
		@Mandatory
		@RegexpConstraint(NAME_PATTERN)
		String getName();

		/** Setter for {@link #getName()}. */
		void setName(String value);

		/**
		 * Function delivering the content of the event, which is sent as JSON.
		 *
		 * <p>
		 * The expression has access to the parameters of the operation. If the result is empty, there is
		 * no event.
		 * </p>
		 */
		@Name(CONTENT)
		@Mandatory
		@ScriptContextVariables(OperationParameterVariables.class)
		Expr getContent();

		/** Setter for {@link #getContent()}. */
		void setContent(Expr value);

		/**
		 * The JSON schema of the content, for the description of the interface.
		 */
		@Name(SCHEMA)
		@Code(language = CodeLanguage.JSON)
		@Nullable
		String getSchema();

		/** Setter for {@link #getSchema()}. */
		void setSchema(String value);

		/**
		 * An example of the content in JSON format, for the description of the interface.
		 */
		@Name(EXAMPLE)
		@Code(language = CodeLanguage.JSON)
		@Nullable
		String getExample();

		/** Setter for {@link #getExample()}. */
		void setExample(String value);

	}

	private List<String> _parameters;

	private QueryExecutor _content;

	/**
	 * Creates an {@link EventSource} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public EventSource(InstantiationContext context, C config) {
		super(context, config);
	}

	/**
	 * The name of the events.
	 */
	public final String getName() {
		return getConfig().getName();
	}

	/**
	 * Prepares the expressions.
	 *
	 * @param parameters
	 *        The names of the parameters of the operation, which are variables in the expressions.
	 * @param withoutSecurity
	 *        Whether the expressions are executed without checking the rights of the account.
	 */
	void compile(List<String> parameters, boolean withoutSecurity) {
		checkJson(Config.SCHEMA, getConfig().getSchema());
		checkJson(Config.EXAMPLE, getConfig().getExample());
		_parameters = parameters;
		_content = QueryExecutor.compile(getConfig().getContent(), parameters);
		if (withoutSecurity) {
			_content.disableSecurity();
		}
	}

	private static void checkJson(String property, String value) {
		if (StringServices.isEmpty(value)) {
			return;
		}
		try {
			JSON.fromString(value);
		} catch (ParseException ex) {
			throw new TopLogicException(I18NConstants.ERROR_NOT_JSON__PROPERTY_PROBLEM.fill(property, ex.getMessage()),
				ex);
		}
	}

	/**
	 * Calculates the content of an event.
	 *
	 * @param parameters
	 *        The values of the parameters of the operation.
	 * @param arguments
	 *        The arguments of the {@link Config#getContent() function}.
	 */
	final Object content(Map<String, Object> parameters, Object... arguments) {
		List<Object> values = new ArrayList<>();
		for (String parameter : _parameters) {
			values.add(parameters.get(parameter));
		}
		values.addAll(List.of(arguments));
		return _content.execute(values.toArray());
	}

}
