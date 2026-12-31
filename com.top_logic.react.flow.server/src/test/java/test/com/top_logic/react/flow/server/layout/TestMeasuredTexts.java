/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.react.flow.server.layout;

import java.util.HashSet;
import java.util.Set;

import junit.framework.TestCase;

import com.top_logic.react.flow.data.Text;
import com.top_logic.react.flow.svg.MeasuredTexts;
import com.top_logic.react.flow.svg.RenderContext;
import com.top_logic.react.flow.svg.TextMetrics;
import com.top_logic.react.flow.svg.TextMetricsImpl;

/**
 * Test for {@link MeasuredTexts}.
 */
public class TestMeasuredTexts extends TestCase {

	private static final String THEME_FONT = "Theme";

	private static final String OTHER_FONT = "Other";

	private static final String BOLD = "bold";

	private final BrowserFonts _browser = new BrowserFonts();

	private final MeasuredTexts _texts = new MeasuredTexts(_browser);

	/**
	 * A report of loaded fonts that changes no text requires no layout, however often it comes.
	 */
	public void testNothingLoaded() {
		_texts.measure("a");
		_texts.measure("b", OTHER_FONT, 20, BOLD);

		assertFalse(_texts.isOutdated());
		assertFalse(_texts.isOutdated());
	}

	/**
	 * A font no text of the diagram uses requires no layout.
	 */
	public void testUnusedFontLoaded() {
		_texts.measure("a");

		_browser.load(OTHER_FONT, null);

		assertFalse(_texts.isOutdated());
	}

	/**
	 * A font that arrives after the layout requires one new layout.
	 */
	public void testUsedFontLoaded() {
		_texts.measure("a");

		_browser.load(THEME_FONT, null);
		assertTrue(_texts.isOutdated());

		_texts.reset();
		_texts.measure("a");
		assertFalse("The new layout used the loaded font.", _texts.isOutdated());
	}

	/**
	 * The check does not replace what the layout measured: a layout that has to wait stays
	 * required.
	 */
	public void testStaysOutdatedUntilLayout() {
		_texts.measure("a");
		_browser.load(THEME_FONT, null);

		assertTrue(_texts.isOutdated());
		assertTrue(_texts.isOutdated());
	}

	/**
	 * The weights of a font are loaded separately.
	 */
	public void testWeightLoaded() {
		_texts.measure("a", OTHER_FONT, 12, null);
		_browser.load(OTHER_FONT, BOLD);
		assertFalse(_texts.isOutdated());

		_texts.measure("a", OTHER_FONT, 12, BOLD);
		assertFalse(_texts.isOutdated());

		_browser.load(OTHER_FONT, null);
		assertTrue(_texts.isOutdated());
	}

	/**
	 * A difference in the height or the baseline alone requires a new layout.
	 */
	public void testLineMetricsChanged() {
		_texts.measure("a");

		_browser._height = 13;
		assertTrue(_texts.isOutdated());

		_browser._height = 12;
		assertFalse(_texts.isOutdated());

		_browser._baseLine = 9;
		assertTrue(_texts.isOutdated());
	}

	/**
	 * Another default font requires a new layout even if its texts have the same size.
	 */
	public void testDefaultFontChanged() {
		_texts.measure("a");

		_browser._defaultFamily = OTHER_FONT;
		assertTrue(_texts.isOutdated());

		_texts.reset();
		assertFalse(_texts.isOutdated());
	}

	/**
	 * Texts of an earlier layout do not count.
	 */
	public void testReset() {
		_texts.measure("a");
		_texts.reset();

		_browser.load(THEME_FONT, null);

		assertFalse(_texts.isOutdated());
	}

	/**
	 * Texts measured in a context derived for a part of the diagram count, too.
	 */
	public void testDerivedContexts() {
		_texts.withZoom(2).withWidestVariants().measure("a", OTHER_FONT, 12);

		_browser.load(OTHER_FONT, null);

		assertTrue(_texts.isOutdated());
	}

	/**
	 * The layout of a {@link Text} is outdated when its font arrives.
	 */
	public void testLayout() {
		Text text = Text.create().setValue("Work package").setFontFamily(OTHER_FONT);
		text.computeIntrinsicSize(_texts, 0, 0, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY);

		_browser.load(THEME_FONT, null);
		assertFalse(_texts.isOutdated());

		_browser.load(OTHER_FONT, null);
		assertTrue(_texts.isOutdated());
	}

	/**
	 * Measures like a browser: a text in a font that is not loaded has the size of a fallback font.
	 */
	private static final class BrowserFonts implements RenderContext {

		private final Set<String> _loaded = new HashSet<>();

		String _defaultFamily = THEME_FONT;

		double _height = 12;

		double _baseLine = 10;

		BrowserFonts() {
			super();
		}

		void load(String family, String weight) {
			_loaded.add(face(family, weight));
		}

		private static String face(String family, String weight) {
			return family + " " + weight;
		}

		@Override
		public String getDefaultFontFamily() {
			return _defaultFamily;
		}

		@Override
		public TextMetrics measure(String text) {
			return measure(text, null, 0, null);
		}

		@Override
		public TextMetrics measure(String text, String fontFamily, double fontSize, String fontWeight) {
			String family = fontFamily == null ? _defaultFamily : fontFamily;
			double charWidth = _loaded.contains(face(family, fontWeight)) ? 7 : 8;
			return new TextMetricsImpl(text.length() * charWidth, _height, _baseLine);
		}
	}

}
