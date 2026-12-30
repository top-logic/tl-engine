/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations.binary;

import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.instance.exporter.XMLInstanceExporter;
import com.top_logic.model.instance.importer.resolver.InstanceResolver;
import com.top_logic.model.search.expr.AccessLike;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.security.DiscoverRight;
import com.top_logic.model.security.ModelAccessRights;

/**
 * {@link XMLInstanceExporter} that writes only what the current user may read.
 *
 * <p>
 * The export contains the values that a secured {@link AccessLike read access} delivers: An attribute
 * the user may not read and an object the user may not discover are left out.
 * </p>
 *
 * @see SecuredInstanceImporter
 */
class SecuredInstanceExporter extends XMLInstanceExporter {

	@Override
	protected boolean isReadable(TLObject obj, TLStructuredTypePart part) {
		return mayRead(obj, part);
	}

	@Override
	protected Object visible(Object value) {
		return DiscoverRight.filter(value);
	}

	@Override
	protected String buildId(InstanceResolver resolver, TLObject obj) {
		return visibleId(resolver, obj);
	}

	/**
	 * Whether the current user may read the given attribute.
	 */
	static boolean mayRead(TLObject obj, TLStructuredTypePart part) {
		return ModelAccessRights.getInstance().isReadAllowed(TLFormObjectBase.editedObject(obj), part);
	}

	/**
	 * The global ID of the given object, <code>null</code>, if the current user may not read it.
	 *
	 * <p>
	 * An ID that is the label of the object is visible to everybody who may discover the object.
	 * </p>
	 */
	static String visibleId(InstanceResolver resolver, TLObject obj) {
		String id;
		try {
			id = resolver.buildId(obj);
		} catch (ReadDenied ex) {
			return null;
		}
		TLStructuredTypePart attribute = resolver.getIdAttribute(obj.tType());
		if (attribute == null || mayRead(obj, attribute)
			|| MetaLabelProvider.INSTANCE.getLabel(obj).equals(id)) {
			return id;
		}
		return null;
	}

}
