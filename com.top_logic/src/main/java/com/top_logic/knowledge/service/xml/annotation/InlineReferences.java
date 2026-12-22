/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.xml.annotation;

import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.meta.MOAnnotation;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.dob.meta.MOReference;
import com.top_logic.model.TLReference;

/**
 * Annotation of a table that stores values of model references in its own columns instead of a link
 * table.
 *
 * <p>
 * A non-composite {@link TLReference} is stored in the table of its owner, the annotated table has a
 * reference to the target object. A composition is stored in the table of its parts, the annotated
 * table has a reference to the container object.
 * </p>
 */
@TagName(InlineReferences.TAG_NAME)
public interface InlineReferences extends MOAnnotation {

	/** Tag name of an {@link InlineReferences} annotation. */
	String TAG_NAME = "inline-references";

	/**
	 * Configuration name of {@link #getReferences()}.
	 */
	String REFERENCES = "references";

	/**
	 * The model references stored in the annotated table.
	 */
	@Name(REFERENCES)
	@Key(InlineReference.NAME)
	@EntryTag(InlineReference.TAG_NAME)
	@DefaultContainer
	List<InlineReference> getReferences();

	/**
	 * The {@link #getReferences()} of the given table itself.
	 *
	 * @return The empty list, if the given type is not annotated.
	 */
	static Collection<InlineReference> of(MetaObject table) {
		InlineReferences annotation =
			table instanceof MOClass type ? type.getAnnotation(InlineReferences.class) : null;
		return annotation == null ? List.of() : annotation.getReferences();
	}

	/**
	 * The columns storing the values of a single model reference.
	 */
	interface InlineReference extends ConfigurationItem {

		/** Tag name of an entry in {@link InlineReferences#getReferences()}. */
		String TAG_NAME = "reference";

		/** Configuration name of {@link #getName()}. */
		String NAME = "name";

		/** Configuration name of {@link #getColumn()}. */
		String COLUMN = "column";

		/** Configuration name of {@link #getReferenceColumn()}. */
		String REFERENCE_COLUMN = "reference-column";

		/** Configuration name of {@link #getOrderColumn()}. */
		String ORDER_COLUMN = "order-column";

		/**
		 * The qualified name of the {@link TLReference}.
		 */
		@Name(NAME)
		@Mandatory
		String getName();

		/**
		 * @see #getName()
		 */
		void setName(String value);

		/**
		 * Name of the {@link MOReference} to the target object, or to the container for a
		 * {@link #getReferenceColumn() composition}.
		 */
		@Name(COLUMN)
		@Mandatory
		String getColumn();

		/**
		 * @see #getColumn()
		 */
		void setColumn(String value);

		/**
		 * Name of the {@link MOReference} to the {@link TLReference} that contains the object.
		 *
		 * @return <code>null</code>, if the reference is no composition: the row belongs to the owner
		 *         of the reference.
		 */
		@Name(REFERENCE_COLUMN)
		@Nullable
		String getReferenceColumn();

		/**
		 * @see #getReferenceColumn()
		 */
		void setReferenceColumn(String value);

		/**
		 * Name of the integer attribute with the position of the object in its container.
		 *
		 * @return <code>null</code>, if the reference is not ordered.
		 */
		@Name(ORDER_COLUMN)
		@Nullable
		String getOrderColumn();

		/**
		 * @see #getOrderColumn()
		 */
		void setOrderColumn(String value);

		/**
		 * Whether the values are stored in the table of the referenced objects.
		 */
		static boolean isStoredInTarget(InlineReference reference) {
			return reference.getReferenceColumn() != null;
		}

		/**
		 * The names of all attributes storing the given reference.
		 */
		static List<String> attributes(InlineReference reference) {
			return Stream
				.of(reference.getColumn(), reference.getReferenceColumn(), reference.getOrderColumn())
				.filter(Objects::nonNull).toList();
		}
	}

}
