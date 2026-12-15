/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.react.temperature;

import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.model.annotate.TLAttributeAnnotation;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLObject;

/**
 * Annotation of an attribute of type <code>demo.temperature:Temperature</code> telling in which
 * unit its value is displayed and entered.
 *
 * <pre>
 * &lt;temperature-unit unit="s -&gt; $s.container().get(`demo.temperature:DemoSite#temperatureUnit`)"/&gt;
 * </pre>
 *
 * <p>
 * An attribute without this annotation displays its value in degrees Celsius.
 * </p>
 *
 * @see TemperatureStorage
 */
@TagName(TemperatureUnitAnnotation.TAG_NAME)
public interface TemperatureUnitAnnotation extends TLAttributeAnnotation {

	/**
	 * Tag name of the annotation.
	 */
	String TAG_NAME = "temperature-unit";

	/**
	 * Configuration name of {@link #getUnit()}.
	 */
	String UNIT = "unit";

	/**
	 * Function computing the unit from the object owning the attribute, see
	 * {@link UnitComputation}.
	 *
	 * <p>
	 * The function receives the object and returns a classifier of the enumeration
	 * <code>demo.temperature:TemperatureUnit</code>. If it returns nothing, the value is displayed in
	 * degrees Celsius. The function is evaluated without access checks: the unit is part of the
	 * display, not of the data the user reads. As TL-Script a function taking the object, e.g.
	 * <code>s -&gt; ...</code>; a Java class implementing {@link UnitComputation} can be given
	 * instead.
	 * </p>
	 */
	@Name(UNIT)
	@Mandatory
	PolymorphicConfiguration<? extends UnitComputation> getUnit();

	/** @see #getUnit() */
	void setUnit(PolymorphicConfiguration<? extends UnitComputation> value);

	/**
	 * Computation of the unit in which a temperature attribute of an object is displayed and
	 * entered.
	 *
	 * @see TemperatureUnitAnnotation#getUnit()
	 */
	interface UnitComputation {

		/**
		 * Computes the unit for the given object.
		 *
		 * <p>
		 * Called without access checks.
		 * </p>
		 *
		 * @param object
		 *        The object owning the annotated attribute.
		 * @return A classifier of the enumeration <code>demo.temperature:TemperatureUnit</code>,
		 *         <code>null</code> for degrees Celsius.
		 */
		TLClassifier unit(TLObject object);

	}

}
