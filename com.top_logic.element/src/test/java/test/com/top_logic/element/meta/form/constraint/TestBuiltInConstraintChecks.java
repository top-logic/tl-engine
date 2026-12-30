/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.element.meta.form.constraint;

import java.util.Collections;

import junit.framework.TestCase;

import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.element.meta.form.constraint.GreaterThanConstraint;
import com.top_logic.element.meta.form.constraint.MandatoryConstraintCheck;
import com.top_logic.element.meta.form.constraint.NumberPatternConstraint;
import com.top_logic.element.meta.form.constraint.RangeConstraintCheck;
import com.top_logic.element.meta.form.constraint.SizeConstraintCheck;

/**
 * Tests for built-in {@link com.top_logic.model.annotate.util.ConstraintCheck} adapters.
 */
public class TestBuiltInConstraintChecks extends TestCase {

	public void testMandatoryRejectsNull() {
		assertNotNull(MandatoryConstraintCheck.INSTANCE.checkValue(null));
	}

	public void testMandatoryRejectsEmptyString() {
		assertNotNull(MandatoryConstraintCheck.INSTANCE.checkValue(""));
	}

	public void testMandatoryRejectsEmptyCollection() {
		assertNotNull(MandatoryConstraintCheck.INSTANCE.checkValue(Collections.emptyList()));
	}

	public void testMandatoryAcceptsNonEmpty() {
		assertNull(MandatoryConstraintCheck.INSTANCE.checkValue("hello"));
	}

	public void testSizeCheckAcceptsValidLength() {
		assertNull(new SizeConstraintCheck(3, 10).checkValue("hello"));
	}

	public void testSizeCheckRejectsTooShort() {
		assertNotNull(new SizeConstraintCheck(3, 10).checkValue("ab"));
	}

	public void testSizeCheckRejectsTooLong() {
		assertNotNull(new SizeConstraintCheck(0, 5).checkValue("toolongstring"));
	}

	public void testSizeCheckRejectsNullWithMinLength() {
		// Null is treated as empty string, consistent with storage-level StringSizeCheck.
		assertNotNull(new SizeConstraintCheck(3, 10).checkValue(null));
	}

	public void testSizeCheckAcceptsNullWithZeroMinLength() {
		assertNull(new SizeConstraintCheck(0, 10).checkValue(null));
	}

	public void testRangeCheckAcceptsInRange() {
		assertNull(new RangeConstraintCheck(1.0, 100.0).checkValue(50.0));
	}

	public void testRangeCheckRejectsBelowMin() {
		assertNotNull(new RangeConstraintCheck(1.0, 100.0).checkValue(0.5));
	}

	public void testRangeCheckRejectsAboveMax() {
		assertNotNull(new RangeConstraintCheck(1.0, 100.0).checkValue(101.0));
	}

	public void testRangeCheckAcceptsNull() {
		assertNull(new RangeConstraintCheck(1.0, 100.0).checkValue(null));
	}

	public void testRangeCheckMinOnly() {
		RangeConstraintCheck check = new RangeConstraintCheck(0.0, null);
		assertNotNull(check.checkValue(-1.0));
		assertNull(check.checkValue(1000.0));
	}

	public void testRangeCheckMaxOnly() {
		RangeConstraintCheck check = new RangeConstraintCheck(null, 100.0);
		assertNull(check.checkValue(-1000.0));
		assertNotNull(check.checkValue(101.0));
	}

	public void testGreaterThan() {
		GreaterThanConstraint.Config<?> config = TypedConfiguration.newConfigItem(GreaterThanConstraint.Config.class);
		GreaterThanConstraint check = TypedConfigUtil.createInstance(config);
		assertNotNull(check.checkValue(-1.0));
		assertNotNull(check.checkValue(0.0));
		assertNotNull(check.checkValue(0L));
		assertNotNull(check.checkValue(Double.NaN));
		assertNull(check.checkValue(0.0062));
		assertNull(check.checkValue(null));
	}

	public void testNumberPattern() {
		NumberPatternConstraint.Config<?> config =
			TypedConfiguration.newConfigItem(NumberPatternConstraint.Config.class);
		NumberPatternConstraint check = TypedConfigUtil.createInstance(config);
		assertNotNull(check.checkValue("abc;;0.0.0"));
		assertNotNull(check.checkValue("0.0.0"));
		assertNotNull("No place for a digit.", check.checkValue("abc"));
		assertNull(check.checkValue("#,##0.00"));
		assertNull(check.checkValue("0.00 'EUR'"));
		assertNull(check.checkValue(null));
	}
}
