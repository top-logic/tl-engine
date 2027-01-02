/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.element.meta.kbbased.storage.PrimitiveStorage;
import com.top_logic.model.TLObject;
import com.top_logic.model.export.PreloadContext;
import com.top_logic.model.export.PreloadContribution;
import com.top_logic.model.export.PreloadOperation;
import com.top_logic.model.search.expr.config.operations.ModelFunctions;

/**
 * Test of the TL-Script function {@link ModelFunctions#preload} for an attribute that has another
 * storage in a subtype.
 */
@SuppressWarnings("javadoc")
public class TestPreload extends AbstractSearchExpressionTest {

	private static final String BASE = "TestPreload:Base";

	private static final String COMPUTED = "TestPreload:Computed";

	public void testComputedOverride() throws Exception {
		TLObject base = newObject(BASE, "base");
		TLObject computed = newObject(COMPUTED, "computed");

		RecordingStorage.PRELOADED.clear();
		Object result = eval("x -> $x.preload(`" + BASE + "#stored`, y -> $y.map(o -> $o.get(`" + BASE + "#stored`)))",
			List.of(base, computed));

		List<Object> expected = new ArrayList<>();
		expected.add(null);
		expected.add("computed");
		assertEquals(expected, result);
		assertEquals("Only the object with a stored value is preloaded.", Set.of(base),
			Set.copyOf(RecordingStorage.PRELOADED));
	}

	/**
	 * {@link PrimitiveStorage} that records the preloaded objects.
	 */
	public static class RecordingStorage extends PrimitiveStorage<PrimitiveStorage.Config<?>> {

		static final List<Object> PRELOADED = new ArrayList<>();

		/**
		 * Creates a {@link RecordingStorage} from configuration.
		 */
		@CalledByReflection
		public RecordingStorage(InstantiationContext context, PrimitiveStorage.Config<?> config) {
			super(context, config);
		}

		@Override
		public PreloadContribution getPreload() {
			return new PreloadOperation() {
				@Override
				public void prepare(PreloadContext context, Collection<?> baseObjects) {
					PRELOADED.addAll(baseObjects);
				}
			};
		}
	}

	public static Test suite() {
		return KBSetup.getKBTest(TestPreload.class,
			ServiceTestSetup.createStarterFactoryForModules(
				(testCase, suiteName) -> {
					TestSuite suite = new TestSuite(testCase);
					suite.setName(suiteName);
					return TestReferersSupported.setupModel(suite, TestPreload.class);
				},
				getModules()));
	}
}
