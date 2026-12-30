/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.graphic.flow.server.script;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import junit.framework.TestCase;

import com.top_logic.graphic.flow.server.script.FlowFactory;
import com.top_logic.model.search.expr.SideEffect;
import com.top_logic.model.search.expr.config.operations.Effect;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;

/**
 * Test that a script building a diagram counts as a script without a lasting effect, so that it also
 * runs in a dry run.
 */
public class TestFlowFactoryEffects extends TestCase {

	/**
	 * Every function of the {@link FlowFactory} only builds a value.
	 */
	public void testNoLastingEffect() {
		int functions = 0;
		for (Method method : FlowFactory.class.getDeclaredMethods()) {
			if (!Modifier.isPublic(method.getModifiers()) || !Modifier.isStatic(method.getModifiers())) {
				continue;
			}
			functions++;
			Effect effect = method.getAnnotation(Effect.class);
			assertTrue("Function without declared effect: " + method.getName(),
				method.isAnnotationPresent(SideEffectFree.class)
					|| (effect != null && effect.value() == SideEffect.NONE));
		}
		assertTrue("The functions are found.", functions > 0);
	}

}
