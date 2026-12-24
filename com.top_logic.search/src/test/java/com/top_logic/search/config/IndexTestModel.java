/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.config;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;

import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

/**
 * Objects of the test model {@code test.searchindex} and configurations read from XML, for the tests of
 * this module and of the modules built on it.
 */
public final class IndexTestModel {

	/** The project type. */
	public static final String PROJECT = "test.searchindex:Project";

	/** The statement type. */
	public static final String STATEMENT = "test.searchindex:Statement";

	/** The material type. */
	public static final String MATERIAL = "test.searchindex:Material";

	/** A class holding a folder of documents. */
	public static final String DOSSIER = "test.searchindex:Dossier";

	/** A class whose objects have no full text. */
	public static final String UNINDEXED = "test.searchindex:Unindexed";

	/** A specialization of {@link #UNINDEXED} that inherits its annotation. */
	public static final String UNINDEXED_CHILD = "test.searchindex:UnindexedChild";

	/** A specialization of {@link #UNINDEXED} whose objects have a full text again. */
	public static final String INDEXED_CHILD = "test.searchindex:IndexedChild";

	/**
	 * A class that inherits an abstract text attribute and an abstract reference without overriding
	 * them.
	 */
	public static final String INHERITING_CHILD = "test.searchindex:InheritingChild";

	/** A class whose label is its internationalized title. */
	public static final String PAGE = "test.searchindex:Page";

	/** A class the access configuration of the tests declares internal. */
	public static final String INTERNAL = "test.searchindex:Internal";

	/** A class with a password attribute. */
	public static final String CREDENTIAL = "test.searchindex:Credential";

	/** A class without annotation in a module whose objects have no full text. */
	public static final String OFF = "test.searchindex.off:Off";

	/** A class with a full text in a module whose objects have no full text. */
	public static final String ON = "test.searchindex.off:On";

	private IndexTestModel() {
		// Static utility.
	}

	/**
	 * Reads a configuration item of the given type from XML whose root element has the given tag.
	 */
	@SuppressWarnings("unchecked")
	public static <C extends ConfigurationItem> C read(Class<C> type, String tag, String xml) {
		ConfigurationDescriptor descriptor = TypedConfiguration.getConfigurationDescriptor(type);
		ConfigurationReader reader =
			new ConfigurationReader(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			Collections.singletonMap(tag, descriptor));
		reader.setSource(CharacterContents.newContent(xml));
		try {
			return (C) reader.read();
		} catch (Exception ex) {
			throw new IllegalArgumentException("Cannot read: " + xml, ex);
		}
	}

	/**
	 * A new object of the given type with the given attribute values; call inside a transaction.
	 */
	public static TLObject create(String type, Map<String, Object> values) {
		TLObject object =
			ModelService.getInstance().getFactory().createObject((TLClass) TLModelUtil.findType(type), null);
		for (Map.Entry<String, Object> value : values.entrySet()) {
			object.tUpdate(object.tType().getPart(value.getKey()), value.getValue());
		}
		return object;
	}

	/**
	 * Sets attribute values of an object; call inside a transaction.
	 */
	public static void update(TLObject object, Map<String, Object> values) {
		for (Map.Entry<String, Object> value : values.entrySet()) {
			object.tUpdate(object.tType().getPart(value.getKey()), value.getValue());
		}
	}

	/**
	 * The classifier of the {@code Kind} enumeration with the given name.
	 */
	public static Object kind(String name) {
		return TLModelUtil.findPart("test.searchindex:Kind#" + name);
	}

	/**
	 * Runs the given change in a transaction of its own and commits it.
	 */
	public static <T> T committed(java.util.function.Supplier<T> change) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			T result = change.get();
			tx.commit();
			return result;
		}
	}

	/**
	 * Deletes the given objects in one transaction.
	 */
	public static void delete(Collection<? extends TLObject> objects) {
		committed(() -> {
			for (TLObject object : objects) {
				object.tDelete();
			}
			return null;
		});
	}

}
