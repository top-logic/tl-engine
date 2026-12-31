/*
 * SPDX-FileCopyrightText: 2001 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.kbbased;


import com.top_logic.dob.MetaObject;
import com.top_logic.element.config.AttributeConfig;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.layout.scripting.recorder.ref.ApplicationObjectUtil;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.impl.util.TLStructuredTypeColumns;

/**
 * Persistent {@link TLStructuredTypePart} implementations.
 *
 * @author <a href="mailto:kbu@top-logic.com">Karsten Buch</a>
 */
public abstract class KBBasedMetaAttribute extends PersistentStructuredTypePart implements TLStructuredTypePart {

	/** Attribute names of attribute. */
	public static final String NAME = AttributeConfig.NAME;

	/**
	 * Reference to the {@link TLClass} owner of the reference aspect of this attribute.
	 */
	public static final String OWNER_REF = ApplicationObjectUtil.META_ELEMENT_ATTR;

	/**
	 * The attribute storing the sort order of attributes with the same {@link #OWNER_REF}
	 * reference.
	 */
	public static final String OWNER_REF_ORDER_ATTR = ApplicationObjectUtil.OWNER_REF_ORDER_ATTR;

	/**
	 * Property deciding about the concrete meta type of the attribute.
	 * 
	 * @see TLStructuredTypeColumns#CLASS_PROPERTY_IMPL
	 * @see TLStructuredTypeColumns#REFERENCE_IMPL
	 * @see TLStructuredTypeColumns#ASSOCIATION_PROPERTY_IMPL
	 * @see TLStructuredTypeColumns#ASSOCIATION_END_IMPL
	 */
	public static final String IMPLEMENTATION_NAME = ApplicationObjectUtil.IMPLEMENTATION_NAME;

	/**
	 * {@link MetaObject} name for {@link TLStructuredTypePart}s.
	 */
	public static final String OBJECT_NAME = ApplicationObjectUtil.META_ATTRIBUTE_OBJECT_TYPE;

    /** Name of the attribute storing the default value. */
    public static final String DEFAULT_VALUE        ="defaultValue";

	public KBBasedMetaAttribute(KnowledgeObject ko) {
		super(ko);
	}

}
