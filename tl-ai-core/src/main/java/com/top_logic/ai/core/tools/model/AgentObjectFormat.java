/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.model;

import com.top_logic.basic.config.AbstractConfigurationValueProvider;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.json.JsonSchemaProvider;
import com.top_logic.basic.json.schema.model.Schema;
import com.top_logic.basic.json.schema.model.StringSchema;
import com.top_logic.basic.thread.ThreadLocalBinding;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.TLObject;
import com.top_logic.model.format.ObjectType;
import com.top_logic.ai.core.agent.RunSecurityBinding;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.ReadFilter;

/**
 * Format of a {@link TLObject}-valued configuration property whose value an agent supplies.
 *
 * <p>
 * The value is the identifier tools exchange with agents ({@link ReadFilter#idOf(TLObject)}),
 * resolved by {@link TidResolver}: an object the reader may not read is refused exactly like one
 * that does not exist. The refusal carries the {@link TidResolver} diagnosis, which tells the model
 * what is wrong with the identifier.
 * </p>
 *
 * <p>
 * Whose rights apply is said by the caller reading the value: a tool binds the rights of its run
 * with {@link #withSecurity(ModelSecurity)} for the duration of the read. Without a bound
 * {@link ModelSecurity}, the value is resolved with {@link RunSecurityBinding#modelSecurity()}: in a
 * run with the model access of the run, outside a run with the read rights of the user of the
 * current thread.
 * </p>
 *
 * <p>
 * The JSON schema of such a property is a string whose description names the form of the identifier
 * and, if the property is annotated with {@link ObjectType}, the expected model type. The type itself
 * is checked by the {@link ObjectType} constraint.
 * </p>
 */
public class AgentObjectFormat extends AbstractConfigurationValueProvider<TLObject> implements JsonSchemaProvider {

	/**
	 * Description of the identifier form in the JSON schema.
	 */
	public static final String ID_DESCRIPTION = "The id of an object in the form 'TypeName:id', as tools report it"
		+ " in the " + ReadFilter.TID + " of the object.";

	/**
	 * Description of the type restriction in the JSON schema, followed by the qualified type name.
	 */
	public static final String TYPE_DESCRIPTION = " The object must be of the model type ";

	/**
	 * The {@link AgentObjectFormat} instance.
	 */
	public static final AgentObjectFormat INSTANCE = new AgentObjectFormat();

	private static final ThreadLocalBinding<ModelSecurity> SECURITY = new ThreadLocalBinding<>();

	private AgentObjectFormat() {
		super(TLObject.class);
	}

	/**
	 * Binds the rights values of this format are resolved with on the current thread.
	 *
	 * @param security
	 *        The rights of the run reading the values.
	 * @return The handle whose {@link AutoCloseable#close() close()} restores the rights bound
	 *         before; to be closed in a {@code finally}.
	 */
	public static ThreadLocalBinding<ModelSecurity>.Handle withSecurity(ModelSecurity security) {
		return SECURITY.bind(security);
	}

	@Override
	protected TLObject getValueNonEmpty(String propertyName, CharSequence propertyValue)
			throws ConfigurationException {
		try {
			return TidResolver.resolve(propertyValue.toString(), security());
		} catch (IllegalArgumentException ex) {
			throw new ConfigurationException(ResKey.text(ex.getMessage()), propertyName, propertyValue, ex);
		}
	}

	/**
	 * The rights an identifier is resolved with: the ones {@link #withSecurity(ModelSecurity)
	 * bound}, otherwise the model access of the run or, outside a run, of the current user.
	 */
	private static ModelSecurity security() {
		ModelSecurity bound = SECURITY.get();
		if (bound != null) {
			return bound;
		}
		return RunSecurityBinding.modelSecurity();
	}

	@Override
	protected String getSpecificationNonNull(TLObject configValue) {
		return ReadFilter.idOf(configValue);
	}

	@Override
	public Schema buildSchema(PropertyDescriptor property) {
		StringBuilder description = new StringBuilder(ID_DESCRIPTION);
		ObjectType objectType = property.getAnnotation(ObjectType.class);
		if (objectType != null) {
			description.append(TYPE_DESCRIPTION).append('\'').append(objectType.value())
				.append("' or one of its specializations.");
		}
		return StringSchema.create().setDescription(description.toString());
	}

}
