/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.react.flow.svg;

import java.util.HashMap;
import java.util.Map;
import java.util.Map.Entry;

/**
 * {@link RenderContext} that remembers the texts a layout measured, to tell later whether the
 * layout still fits them.
 *
 * <p>
 * Texts are measured by a base context. In a browser, the result depends on the fonts loaded so
 * far: a text measured before its font is available gets the size it has in a fallback font.
 * {@link #isOutdated()} measures the texts again and compares, so it finds exactly the fonts that
 * matter for the layout, whatever the browser reports as loaded.
 * </p>
 *
 * <p>
 * Each text is remembered once for each font it was measured in. {@link #isOutdated()} therefore
 * costs at most the text measurement of a layout, and stops at the first difference.
 * </p>
 */
public class MeasuredTexts implements RenderContext {

	private final RenderContext _base;

	/** The {@link #getDefaultFontFamily()} the remembered texts were measured with. */
	private String _defaultFontFamily;

	/** The results of the measurements since the last {@link #reset()}. */
	private final Map<Font, Map<String, TextMetrics>> _measured = new HashMap<>();

	/**
	 * Creates a {@link MeasuredTexts}.
	 *
	 * @param base
	 *        The context to measure texts with.
	 */
	public MeasuredTexts(RenderContext base) {
		_base = base;
		_defaultFontFamily = base.getDefaultFontFamily();
	}

	/**
	 * Forgets all texts measured so far, to be called before a new layout.
	 */
	public void reset() {
		_measured.clear();
		_defaultFontFamily = _base.getDefaultFontFamily();
	}

	/**
	 * Whether a text measured since the last {@link #reset()} has another size now, or the
	 * {@link #getDefaultFontFamily() default font} is another one.
	 */
	public boolean isOutdated() {
		if (!_defaultFontFamily.equals(_base.getDefaultFontFamily())) {
			return true;
		}
		for (Entry<Font, Map<String, TextMetrics>> texts : _measured.entrySet()) {
			Font font = texts.getKey();
			for (Entry<String, TextMetrics> text : texts.getValue().entrySet()) {
				if (!sameSize(text.getValue(), font.measure(_base, text.getKey()))) {
					return true;
				}
			}
		}
		return false;
	}

	private static boolean sameSize(TextMetrics m1, TextMetrics m2) {
		return m1.getWidth() == m2.getWidth() && m1.getHeight() == m2.getHeight()
			&& m1.getBaseLine() == m2.getBaseLine();
	}

	@Override
	public String getDefaultFontFamily() {
		return _base.getDefaultFontFamily();
	}

	@Override
	public String getDefaultFontDeclaration() {
		return _base.getDefaultFontDeclaration();
	}

	@Override
	public double getDefaultFontSizePx() {
		return _base.getDefaultFontSizePx();
	}

	@Override
	public double getZoom() {
		return _base.getZoom();
	}

	@Override
	public boolean isWidestVariants() {
		return _base.isWidestVariants();
	}

	@Override
	public TextMetrics measure(String text) {
		return measure(text, null, 0, null);
	}

	@Override
	public TextMetrics measure(String text, String fontFamily, double fontSize, String fontWeight) {
		Font font = new Font(fontFamily, fontSize, fontWeight);
		TextMetrics result = font.measure(_base, text);
		_measured.computeIfAbsent(font, f -> new HashMap<>()).put(text, result);
		return result;
	}

	/**
	 * The font properties of a measured text, see
	 * {@link RenderContext#measure(String, String, double, String)}.
	 */
	private record Font(String family, double size, String weight) {

		TextMetrics measure(RenderContext context, String text) {
			return context.measure(text, family, size, weight);
		}

	}

}
