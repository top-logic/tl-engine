/*
 * SPDX-FileCopyrightText: 2002 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.wrap;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.model.TLNamed;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.form.TracingScope;
import com.top_logic.tool.boundsec.wrap.AbstractBoundWrapper;

/**
 * Interface for Wrapper.
 * 
 * @author    <a href="mailto:mga@top-logic.com">Michael Gänsler</a>
 */
public interface Wrapper extends WrapperLifecycle, TLNamed, ValueProvider {

    /**
	 * Return the attribute value for the given key.
	 * 
	 * May be overridden to return data form sources other than the KO. e.g.
	 * {@link AbstractBoundWrapper}.
	 *
	 * @param attributeName
	 *        The name of the needed attribute.
	 * @return The read value or <code>null</code>, if reading fails.
	 */
    @Override
	default Object getValue(String attributeName) {
		return tGetData(attributeName);
	}
    
    /**
     * Set the attribute value defined by the given name to the given one.
     * 
     * @param    attributeName     The name of the attribute to be set.
     * @param    aValue    The value to be set. (Should be a Java primitive)
     */
    @Override
	default void setValue(String attributeName, Object aValue) {
		tSetData(attributeName, aValue);
	}

	/**
	 * Reads the value through {@link #getValue(String)} with the part's name.
	 *
	 * <p>
	 * In a {@link TracingScope}, the read is traced and resolved through the scope's overlays.
	 * </p>
	 */
	@Override
	default Object tValue(TLStructuredTypePart part) {
		TracingScope scope = TracingScope.current();
		if (scope != null) {
			Object overlayValue = scope.read(this, part);
			if (overlayValue != TracingScope.PLAIN) {
				return overlayValue;
			}
		}
		return getValue(part.getName());
	}

	/**
	 * Updates the value through {@link #setValue(String, Object)} with the part's name.
	 */
	@Override
	default void tUpdate(TLStructuredTypePart part, Object value) {
		setValue(part.getName(), value);
	}

	/**
	 * Returns a list with the names of all attributes of this {@link Wrapper}.
	 * 
	 * <p>
	 * These are the names of the attributes of the {@link #tHandle() underlying knowledge object}.
	 * </p>
	 * 
	 * @return The list of attribute names.
	 */
	default Set<String> getAllAttributeNames() {
		return tHandle().getAllAttributeNames();
	}
    
	/**
	 * Returns a mapping contains all values of this wrapper.
	 * 
	 * <p>
	 * The mapping maps the name of an attribute to its value in this {@link TLObject}.
	 * </p>
	 * 
	 * @return A map containing all values of this wrapper.
	 */
	default Map<String, Object> getAllValues() {
		Map<String, Object> result = new LinkedHashMap<>();
		KnowledgeItem handle = tHandle();
		for (String attributeName : handle.getAllAttributeNames()) {
			result.put(attributeName, getValue(attributeName));
		}
		return result;
	}

	/**
	 * Returns the String value of the given attribute.
	 * 
	 * @param    aName    Attribute name.
	 * @return   Value of the attribute, <code>null</code> if the attribute has no value.
	 * @see      #setString(java.lang.String, java.lang.String)
	 */
	default String getString(String aName) {
		return ((String) this.getValue(aName));
	}

    /**
     * Returns the int value of the given attribute.
     * 
     * @param    aName    Name of the requested attribute.
     * @return   The value of the attribute or 0, if no such attribute defined.
     */
	default int getInt(String aName) {
		Object theNum = this.getValue(aName);
		if (theNum == null) {
			return 0;
		} else {
			return ((Number) theNum).intValue();
		}
	}

    /**
     * Return the Integer value of the given attribute.
     * 
     * @param    aName    The name of the requested attribute.
     * @return   The value of the requested attribute.
     * @see      #setInteger(String, Integer)
     */
	default Integer getInteger(String aName) {
		return (Integer) this.getValue(aName);
	}

    /**
     * Return the boolean value of the given attribute.
     * 
     * @param    aName    The name of the requested attribute.
     * @return   The value of the requested attribute.
     * @see      #setBoolean(String, boolean)
     */
	default boolean getBooleanValue(String aName) {
		Boolean theResult = this.getBoolean(aName);

		return ((theResult != null) ? theResult.booleanValue() : false);
	}

    /**
     * Return the boolean value of the given attribute.
     * 
     * @param    aName    The name of the requested attribute.
     * @return   The value of the requested attribute.
     * @see      #setBoolean(String, Boolean)
     */
	default Boolean getBoolean(String aName) {
		return (Boolean) this.getValue(aName);
	}

    /**
     * Return the date value of the given attribute.
     * 
     * @param    aName    The name of the requested attribute.
     * @return   The value of the requested attribute.
     * @see      #setDate(String, Date)
     */
	default Date getDate(String aName) {
		return (Date) this.getValue(aName);
	}

    /**
     * Return the long value of the given attribute.
     * 
     * @param    aName    The name of the requested attribute.
     * @return   The value of the requested attribute.
     * @see      #setLong(String, long)
     */
	default Long getLong(String aName) {
		return (Long) this.getValue(aName);
	}

    /**
     * Return the long value of the given attribute.
     * 
     * @param    aName    The name of the requested attribute.
     * @return   The value of the requested attribute.
     * @see      #setLong(String, long)
     */
	default long getLongValue(String aName) {
		Object value = this.getValue(aName);
		if (value == null) {
			return 0L;
		} else {
			return ((Number) value).longValue();
		}
	}

    /**
     * Return the boolean value of the given attribute.
     * 
     * @param    aName    The name of the requested attribute.
     * @return   The value of the requested attribute.
     * @see      #setFloat(String, Float)
     */
	default Float getFloat(String aName) {
		return (Float) this.getValue(aName);
	}

    /**
     * Return the double value of the given attribute.
     * 
     * @param    aName    The name of the requested attribute.
     * @return   The value of the requested attribute.
     */
	default Double getDouble(String aName) {
		return (Double) this.getValue(aName);
	}

    /**
     * Set the value of the given attribute.
     * 
     * @param    aName     The name of attribute to be set.
     * @param    aValue    Value of attribute to be set.
     * @see      #getDate(String)
     */
	default void setDate(String aName, Date aValue) {
		this.setValue(aName, aValue);
	}

    /**
     * Set the value of the given attribute.
     * 
     * @param    aName     The name of attribute to be set.
     * @param    aValue    Value of attribute to be set.
     * @see      #getLong(String)
     */
	default void setLong(String aName, long aValue) {
		this.setValue(aName, Long.valueOf(aValue));
	}

    /**
     * Set the value of the given attribute.
     * 
     * @param    aName     The name of attribute to be set.
     * @param    aValue    Value of attribute to be set.
     * @see      #getLong(String)
     */
	default void setLong(String aName, Long aValue) {
		this.setValue(aName, aValue);
	}

    /**
     * Set the value of the given attribute.
     * 
     * @param    aName     The name of attribute to be set.
     * @param    aValue    Value of attribute to be set.
     * @see      #getFloat(String)
     */
	default void setFloat(String aName, Float aValue) {
		this.setValue(aName, aValue);
	}

    /**
     * Set the value of the given attribute.
     * 
     * @param    aName     The name of attribute to be set.
     * @param    aValue    Value of attribute to be set.
     * @see      #getInteger(String)
     */
	default void setInteger(String aName, int aValue) {
		this.setInteger(aName, Integer.valueOf(aValue));
	}

    /**
     * Set the value of the given attribute.
     * 
     * @param    aName     The name of attribute to be set.
     * @param    aValue    Value of attribute to be set.
     * @see      #getInteger(String)
     */
	default void setInteger(String aName, Integer aValue) {
		this.setValue(aName, aValue);
	}

    /**
     * Set the value of the given attribute.
     * 
     * @param    aName    The name of attribute to be set.
     * @param    aValue   Value of attribute to be set.
     * @see      #getBooleanValue(String)
     */
	default void setBoolean(String aName, boolean aValue) {
		this.setBoolean(aName, aValue ? Boolean.TRUE : Boolean.FALSE);
	}

    /**
     * Set the value of the given attribute.
     * 
     * @param    aName     The name of attribute to be set.
     * @param    aValue    Value of attribute to be set.
     * @see      #getBoolean(String)
     */
	default void setBoolean(String aName, Boolean aValue) {
		this.setValue(aName, aValue);
	}

	/**
	 * Set the value of the given attribute.
	 * 
	 * @param    aName     The name of attribute to be set.
	 * @param    aValue    Value of attribute to be set.
	 * @see      #getString(String)
	 */
	default void setString(String aName, String aValue) {
		this.setValue(aName, aValue);
	}

	/**
	 * Access to a directly referenced object.
	 * 
	 * @param dynamicType
	 *        The expected return type.
	 * @param attributeName
	 *        The name of the reference attribute.
	 * @return The referenced object, or <code>null</code>, if the reference is empty.
	 */
	default <T> T getReference(Class<T> dynamicType, String attributeName) {
		return tGetDataReference(dynamicType, attributeName);
	}

	/**
	 * Sets a reference attribute.
	 * 
	 * @param attributeName
	 *        The name of the reference attribute.
	 * @param value
	 *        The referenced object, or <code>null</code> to clear the reference.
	 */
	default void setReference(String attributeName, TLObject value) {
		AbstractWrapper.setReference(this, attributeName, value);
	}

}
