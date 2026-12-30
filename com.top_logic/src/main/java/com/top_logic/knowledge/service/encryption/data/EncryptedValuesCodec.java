/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.encryption.data;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import com.top_logic.basic.UnreachableAssertion;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.encryption.EncryptionService;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.knowledge.service.db2.AbstractFlexData;
import com.top_logic.knowledge.service.db2.AbstractFlexDataManager;
import com.top_logic.knowledge.service.db2.DataTransformationChain;
import com.top_logic.knowledge.service.db2.FlexData;
import com.top_logic.knowledge.service.db2.NoFlexData;
import com.top_logic.knowledge.service.db2.SerializingTransformer;
import com.top_logic.knowledge.service.db2.TransformingFlexDataManager.DataTransformation;

/**
 * Access to the values an {@link EncryptedFlexDataManager} stores together in the binary attribute
 * {@link SerializingTransformer#ENCODED_ATTRIBUTE} of an object, for code working on the rows of
 * the {@link AbstractFlexDataManager#FLEX_BINARY_DATA table of binary values}, e.g. a migration.
 */
public class EncryptedValuesCodec {

	private final DataTransformation _transformation;

	/**
	 * Creates an {@link EncryptedValuesCodec} using the key of the {@link EncryptionService}.
	 *
	 * @throws IllegalStateException
	 *         If the {@link EncryptionService} is not started or has no key.
	 */
	public EncryptedValuesCodec() throws IllegalStateException {
		if (!EncryptionService.Module.INSTANCE.isActive()) {
			throw new IllegalStateException("The encryption service is not started.");
		}
		// Fails without key.
		EncryptionService.getInstance().getEncryption();

		// In its default configuration, the serializer includes all values it is given.
		_transformation = new DataTransformationChain(
			new SerializingTransformer(TypedConfiguration.newConfigItem(SerializingTransformer.Config.class)),
			new EncryptingTransformer());
	}

	/**
	 * Reads the values from the content of the attribute
	 * {@link SerializingTransformer#ENCODED_ATTRIBUTE}.
	 *
	 * @param content
	 *        The content as it is stored.
	 * @return The values by attribute name.
	 * @throws IOException
	 *         If the content cannot be decrypted with the key of the application.
	 */
	public Map<String, Object> decode(BinaryData content) throws IOException {
		try {
			FlexData stored = noValues();
			stored.setAttributeValue(SerializingTransformer.ENCODED_ATTRIBUTE, content);
			FlexData values = _transformation.decode(stored, false);

			Map<String, Object> result = new HashMap<>();
			for (String attribute : values.getAttributes()) {
				result.put(attribute, values.getAttributeValue(attribute));
			}
			return result;
		} catch (RuntimeException | UnreachableAssertion ex) {
			throw new IOException("The content cannot be decrypted with the key of the application.", ex);
		}
	}

	/**
	 * Creates the content of the attribute {@link SerializingTransformer#ENCODED_ATTRIBUTE}.
	 *
	 * @param values
	 *        The values by attribute name, none of them binary.
	 * @return The content to store, <code>null</code> without values.
	 */
	public BinaryData encode(Map<String, Object> values) {
		FlexData decoded = _transformation.decode(noValues(), true);
		for (Map.Entry<String, Object> entry : values.entrySet()) {
			decoded.setAttributeValue(entry.getKey(), entry.getValue());
		}
		// The selection of attributes in the default configuration does not depend on the type.
		FlexData stored = _transformation.encode("", decoded);
		return (BinaryData) stored.getAttributeValue(SerializingTransformer.ENCODED_ATTRIBUTE);
	}

	private static FlexData noValues() {
		return AbstractFlexData.createMutableCopy(NoFlexData.INSTANCE);
	}

}
