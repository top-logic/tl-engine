/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.model;

import com.top_logic.ai.core.document.ObjectFiles;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.tools.parameters.DeclaredParameters;
import com.top_logic.basic.config.AbstractConfigurationValueProvider;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.json.JsonSchemaProvider;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.json.schema.model.Schema;
import com.top_logic.basic.json.schema.model.StringSchema;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.TLObject;

/**
 * Format of a file an agent supplies.
 *
 * <p>
 * The value is the identifier of the object carrying the file ({@link ReadFilter#idOf(TLObject)}),
 * see {@link ObjectFiles}. It is resolved by {@link TidResolver#resolveFile(String, ModelSecurity)}
 * with the rights an {@link AgentObjectFormat} uses, bound by
 * {@link AgentObjectFormat#withSecurity(ModelSecurity)}. An object the reader may not read and one
 * without a file are refused exactly like one that does not exist.
 * </p>
 *
 * <p>
 * The file parameters of {@link DeclaredParameters} have this format without declaring it.
 * </p>
 *
 * <p>
 * A file does not know the object it was read from, therefore it is written as its name.
 * </p>
 */
public class AgentFileFormat extends AbstractConfigurationValueProvider<BinaryData> implements JsonSchemaProvider {

	/**
	 * Description of the identifier form in the JSON schema.
	 */
	public static final String ID_DESCRIPTION = "The id of the object carrying the file in the form 'TypeName:id',"
		+ " as tools report it. Pass the id, never the content of the file.";

	/**
	 * The {@link AgentFileFormat} instance.
	 */
	public static final AgentFileFormat INSTANCE = new AgentFileFormat();

	private AgentFileFormat() {
		super(BinaryData.class);
	}

	/** An empty identifier names no object, it does not stand for no file. */
	@Override
	protected BinaryData getValueEmpty(String propertyName) throws ConfigurationException {
		return getValueNonEmpty(propertyName, "");
	}

	@Override
	protected BinaryData getValueNonEmpty(String propertyName, CharSequence propertyValue)
			throws ConfigurationException {
		try {
			return TidResolver.resolveFile(propertyValue.toString(), AgentObjectFormat.security());
		} catch (IllegalArgumentException ex) {
			throw new ConfigurationException(ResKey.text(ex.getMessage()), propertyName, propertyValue, ex);
		}
	}

	@Override
	protected String getSpecificationNonNull(BinaryData configValue) {
		return configValue.getName();
	}

	@Override
	public Schema buildSchema(PropertyDescriptor property) {
		return StringSchema.create().setDescription(ID_DESCRIPTION);
	}

}
