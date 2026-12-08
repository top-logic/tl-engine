/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.config.constraint.impl;

import java.util.List;

import junit.framework.TestCase;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.config.constraint.check.ConstraintChecker;
import com.top_logic.basic.config.constraint.check.ConstraintFailure;
import com.top_logic.basic.util.ResKey;

/**
 * Test case for {@link NotEmpty}.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@SuppressWarnings("javadoc")
public class TestNotEmpty extends TestCase {

	public interface Config extends ConfigurationItem {

		String URL = "url";

		@Name(URL)
		@Nullable
		@Constraint(NotEmpty.class)
		String getUrl();

		void setUrl(String value);
	}

	public void testNonEmptyValueAccepted() throws ConfigurationException {
		assertEquals(List.of(), check(" ldap://localhost:389 "));
	}

	public void testEmptyValueRejected() throws ConfigurationException {
		assertRejected("");
	}

	public void testWhitespaceValueRejected() throws ConfigurationException {
		assertRejected(" \t\n ");
	}

	public void testNullValueRejected() throws ConfigurationException {
		assertRejected(null);
	}

	private void assertRejected(String value) throws ConfigurationException {
		List<ConstraintFailure> failures = check(value);
		assertEquals(1, failures.size());
		ConstraintFailure failure = failures.get(0);
		assertFalse(failure.isWarning());
		assertEquals(Config.URL, failure.getContextProperty().getPropertyName());
		assertEquals(I18NConstants.MUST_NOT_BE_EMPTY__PROPERTY.fill(ResKey.text(Config.URL)),
			failure.getConstraintName());
	}

	private List<ConstraintFailure> check(String value) throws ConfigurationException {
		Config config = TypedConfiguration.newConfigItem(Config.class);
		config.setUrl(value);

		ConstraintChecker checker = new ConstraintChecker();
		checker.check(config);
		return checker.getFailures();
	}

}
