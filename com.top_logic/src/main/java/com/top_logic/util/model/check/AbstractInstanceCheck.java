/*
 * SPDX-FileCopyrightText: 2020 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.model.check;

import com.top_logic.basic.col.Sink;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.resources.TLTypePartResourceProvider;

/**
 * Base class for {@link InstanceCheck} testing a single attribute.
 * 
 * @see #getAttribute()
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public abstract class AbstractInstanceCheck implements InstanceCheck {

	private final TLStructuredTypePart _attribute;

	/**
	 * Creates a {@link AbstractInstanceCheck}.
	 *
	 * @param attribute
	 *        See {@link #getAttribute()}.
	 */
	public AbstractInstanceCheck(TLStructuredTypePart attribute) {
		_attribute = attribute;
	}

	/**
	 * The attribute that has the constraint to be checked.
	 */
	public final TLStructuredTypePart getAttribute() {
		return _attribute;
	}

	@Override
	public final void check(Sink<ResKey> problems, TLObject object) {
		if (!getAttribute().tValid()) {
			return;
		}

		internalCheck(problems, object);
	}

	/**
	 * Implementation of {@link #check(Sink, TLObject)}.
	 */
	protected abstract void internalCheck(Sink<ResKey> problems, TLObject object);

	/**
	 * The value of the checked attribute of the given object.
	 */
	protected final Object getValue(TLObject object) {
		return object.tValue(getAttribute());
	}

	/**
	 * Wraps the given problem with location information where the problematic value is located.
	 */
	protected final ResKey withLocation(TLObject object, ResKey problem) {
		return I18NConstants.ERROR_CONSTRAINT_VIOLATED__OBJECT_ATTRIBUTE_MESSAGE.fill(label(object), label(_attribute),
			withLabels(problem));
	}

	/**
	 * The given message with each object it names replaced by its label.
	 *
	 * <p>
	 * The message is displayed after the transaction failed: an object created in it has no label
	 * then.
	 * </p>
	 */
	private ResKey withLabels(ResKey message) {
		Object[] arguments = message.arguments();
		if (arguments == null) {
			return message;
		}
		Object[] labels = arguments.clone();
		boolean changed = false;
		for (int n = 0; n < labels.length; n++) {
			if (labels[n] instanceof TLObject object && !(object instanceof TLModelPart)) {
				labels[n] = label(object);
				changed = true;
			}
		}
		return changed ? message.plain().asResKeyN().fill(labels) : message;
	}

	/**
	 * A label for the given attribute.
	 */
	protected Object label(TLStructuredTypePart attribute) {
		return TLTypePartResourceProvider.labelKey(attribute);
	}

	/**
	 * A label for the given object.
	 */
	protected Object label(TLObject object) {
		// The LabelProviderService is not started when the system boots and the first checks
		// happen. Since it depends on the ModelService, it is not possible to declare a dependency
		// on the LabelProviderService.
		if (LabelProviderService.Module.INSTANCE.isActive()) {
			String label = MetaLabelProvider.INSTANCE.getLabel(object);
			if (label == null || label.isEmpty()) {
				if (object != null) {
					return I18NConstants.OBJECT_WITHOUT_NAME__TYPE.fill(object.tType());
				}
			}
			return label;
		} else {
			if (object == null) {
				return "null";
			}
			return object.toString();
		}
	}

}
