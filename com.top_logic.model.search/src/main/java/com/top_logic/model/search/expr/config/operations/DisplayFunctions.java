/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations;

import static com.top_logic.model.search.expr.SearchExpression.*;
import static com.top_logic.model.search.expr.WithFlatMapSemantics.*;

import java.awt.Color;
import java.util.HashMap;
import java.util.Map;

import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.module.services.ServletContextService;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.TypeSpec;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.Resource;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.mig.util.ColorUtil;
import com.top_logic.mig.util.HSLColor;
import com.top_logic.util.TLContextManager;

/**
 * TL-Script functions for the display of values.
 */
@ScriptPrefix("")
public class DisplayFunctions extends TLScriptFunctions {

	/**
	 * <b>Label</b>
	 *
	 * <p>
	 * The label for the object in the requested language. The label is usually the name of the
	 * object. Uses the "Label Provider Service" to generate the label. That means in particular,
	 * <em>no automatic translation</em> is performed.
	 * </p>
	 *
	 * <p>
	 * If no language is specified, the language in which the script is executed is used. If a
	 * language which is not supported is specified, the result is unspecified.
	 * </p>
	 *
	 * <pre>$myProject.label("de") // "Brot backen"
	 * $myProject.label("en") // "Bake bread"
	 * $myProject.label("eo") // Undefined, as Esperanto is not supported.</pre>
	 *
	 * @param object
	 *        The object for which the label should be fetched. Everything that can be processed by the
	 *        "Label Provider Service" can be passed. What that includes and excludes depends on the
	 *        configuration of that service in the particular application.
	 * @param lang
	 *        The language for which the label should be returned. Both ISO 639-1 codes and 'Locale' objects
	 *        can be used. Type: String or 'Locale'. Default: The default is the language in which the
	 *        script is executed. In general, that is the language of the user for whom the script is
	 *        executed. If, on the other side, the script is not executed for a user but for example in a
	 *        background task, the language of the application is used.
	 * @return Type: <code>String</code>.
	 */
	@Label("Label")
	@SideEffectFree
	public static String label(@Mandatory Object object, Object lang) {
		return TLContextManager.getSubSession().withLocale(asLocaleNullable(lang),
			() -> MetaLabelProvider.INSTANCE.getLabel(object));
	}

	/**
	 * Creates a <code>ThemeImage</code> with a given source.
	 *
	 * <pre>icon("css:far fa-thumbs-up")
	 *
	 * icon("/images/img.png")</pre>
	 *
	 * @param iconSource
	 *        Source from which the image is constructed. A character string is expected to be an icon
	 *        definition, e.g. "css:fa-solid fa-font-awesome". For all other objects, the icon that is
	 *        configured to display the link to the object is supplied. Type: String or arbitrary object.
	 * @return Type: <code>ThemeImage</code>.
	 */
	@Label("Images")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static ThemeImage icon(@Mandatory Object iconSource) {
		return asImage(iconSource);
	}

	/**
	 * Creates a resource object with the given values. A resource object corresponds to the
	 * representation of an object in the application interface. The representation consists of an
	 * icon and a descriptive text. A tooltip is optionally displayed above both and when clicking on
	 * the representation, the application jumps to the standard view of the represented object. With
	 * the resource function, either the representation of a specified object can be adapted, or a
	 * self-defined jump target with freely definable values can be created.
	 *
	 * <pre>resource(null, "css:far fa-thumbs-up", #("Daumen hoch"&#64;de,"Thumbs up"&#64;en), "Some tooltip")</pre>
	 *
	 * @param userObject
	 *        The object that serves as the basis for the resource. Type: User object.
	 * @param icon
	 *        An icon that will be displayed. Type: Icon/Icon Source. Default: The icon for the given type
	 *        (e.g. "application/pdf") or the icon of the user object.
	 * @param label
	 *        The text to be displayed. Type: String/Internationalized text. Default: The icon for the
	 *        specified user object.
	 * @param tooltip
	 *        The tooltip that will be displayed above the rendering. Type: String/Internationalized text.
	 *        Default: The tooltip for the specified label (if the label was specified as a translation
	 *        key). If no label was specified, the tooltip for the specified user object.
	 * @param cssClass
	 *        CSS class to add to the rendering. Type: String.
	 * @param url
	 *        The URL to be opened when the resource is clicked. Type: string. Default: Jump to the
	 *        specified user object.
	 * @param type
	 *        The MIME type from which an icon should be derived if not explicitly given (e.g.
	 *        "application/pdf"). Type: String.
	 * @return Type: resource.
	 */
	@Label("Resource")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	@ResultType(TypeSpec.RESOURCE_TYPE)
	public static Object resource(Object userObject, Object icon, Object label, Object tooltip, Object cssClass,
			Object url, Object type) {
		ResKey labelKey = asMessage(label);
		ResKey tooltipKey = asMessage(tooltip);
		if (tooltipKey == null && labelKey != null) {
			tooltipKey = labelKey.tooltip();
		}
		return Resource.resourceFor(userObject, labelKey, asImageOptional(icon), tooltipKey, asString(url, null),
			asString(type, null), asString(cssClass, null));
	}

	private static ResKey asMessage(Object value) {
		return value == null || value instanceof ResKey ? (ResKey) value : ResKey.text(asString(value));
	}

	/**
	 * Generates a color value either from a CSS color description or via the components in the
	 * red-green-blue or HSL color space.
	 *
	 * <p>
	 * <b>All colors of the rainbow</b>
	 * </p>
	 *
	 * <pre>count(0, 360, 20).map(h -&gt; color(h: $h, s:80))</pre>
	 *
	 * <p>
	 * <b>Output:</b> List with the colors of the rainbow
	 * </p>
	 *
	 * @param css
	 *        The CSS color description. Type: String.
	 * @param r
	 *        The red value (0..255). Type: Number. Default: 0.
	 * @param g
	 *        The green value (0..255). Type: Number. Default: 0.
	 * @param b
	 *        The blue value (0..255). Type: Number. Default: 0.
	 * @param a
	 *        The alpha value (0..255). Type: Number. Default: 255.
	 * @param from
	 *        Sample color. Type: Color.
	 * @param h
	 *        The hue angle (0..360). Type: Number. Default: 0.
	 * @param s
	 *        The saturation (0..100). Type: Number. Default: 100.
	 * @param l
	 *        The luminance (0..100). Type: Number. Default: 50.
	 * @return The color that corresponds to the specified values. The following rules apply in the specified
	 *         order:
	 *
	 *         <ul>
	 *         <li>If <code>css</code> is specified, the description is translated into a color. If
	 *         <code>a</code> is also specified, then this alpha value is applied to the color. All other
	 *         values are ignored.</li>
	 *         <li>If either <code>r</code>, <code>g</code>, or <code>b</code> is specified, a color is
	 *         created in the RGB color space. If <code>a</code> is also specified, then this alpha value is
	 *         applied to the color. All other values are ignored.</li>
	 *         <li>A color is created in the HSL color space from the specified values <code>h</code>,
	 *         <code>s</code>, and <code>l</code>. Missing values are taken from the sample color
	 *         <code>from</code> if this is specified. Without a sample color, missing values are filled with
	 *         the specified default values.</li>
	 *         </ul>
	 */
	@Label("Create color")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@ResultType(TypeSpec.COLOR_TYPE)
	public static Color color(Object css, Object r, Object g, Object b, Object a, Object from, Object h, Object s,
			Object l) {
		String name = asString(css);
		if (!name.isEmpty()) {
			Color cssColor = ColorUtil.cssColor(name);
			return a == null ? cssColor
				: new Color(cssColor.getRed(), cssColor.getGreen(), cssColor.getBlue(), asInt(CALL, a));
		}

		int alpha = asInt(CALL, a, 255);
		if (r != null || g != null || b != null) {
			return new Color(asInt(CALL, r, 0), asInt(CALL, g, 0), asInt(CALL, b, 0), alpha);
		}

		HSLColor base = from == null ? null : new HSLColor(toColor(from));
		float hue = h == null ? (base == null ? 0 : base.getHue()) : asFloat(CALL, h);
		float saturation = s == null ? (base == null ? 100 : base.getSaturation()) : asFloat(CALL, s);
		float luminance = l == null ? (base == null ? 50 : base.getLuminance()) : asFloat(CALL, l);
		return HSLColor.toRGB(hue, saturation, luminance, alpha / 255.0f);
	}

	private static Color toColor(Object value) {
		return value instanceof Color color ? color : ColorUtil.cssColor(asString(value));
	}

	/**
	 * Splits a color into its components.
	 *
	 * <p>
	 * <b>Analyze CSS color</b>
	 * </p>
	 *
	 * <pre>"red".colorValues()</pre>
	 *
	 * <p>
	 * <b>Output:</b>
	 * </p>
	 *
	 * <pre>{
	 *     r: 255,
	 *     g: 0,
	 *     b: 0,
	 *     a: 255,
	 *     h: 0,
	 *     s: 100,
	 *     l: 50
	 * }</pre>
	 *
	 * @param color
	 *        The color to be analyzed. Type: Color.
	 * @return The analysis result contains the following properties:
	 *
	 *         <ul>
	 *         <li><code>r</code> the red value.</li>
	 *         <li><code>g</code> the green value.</li>
	 *         <li><code>b</code> the blue value.</li>
	 *         <li><code>a</code> the alpha value.</li>
	 *         <li><code>h</code> the color angle.</li>
	 *         <li><code>s</code> The saturation.</li>
	 *         <li><code>l</code> The colorfulness.</li>
	 *         </ul>
	 */
	@Label("Analyze color")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static Map<String, Object> colorValues(@Mandatory Object color) {
		Color rgb = color == null ? Color.black : toColor(color);
		HSLColor hsl = new HSLColor(rgb);
		Map<String, Object> values = new HashMap<>();
		values.put("h", toNumber(hsl.getHue()));
		values.put("s", toNumber(hsl.getSaturation()));
		values.put("l", toNumber(hsl.getLuminance()));
		values.put("r", toNumber(rgb.getRed()));
		values.put("g", toNumber(rgb.getGreen()));
		values.put("b", toNumber(rgb.getBlue()));
		values.put("a", toNumber(rgb.getAlpha()));
		return values;
	}

	/**
	 * Looks up the value of a variable that is defined in the current theme. A theme can define
	 * colors, icons and dimensions, among other things. In a CSS file, a theme variable
	 * <code>my-var</code> is available via the expression <code>var(--my-var)</code>. The same
	 * variable can be evaluated via TL script using the expression <code>themeVar("my-var")</code>.
	 *
	 * <p>
	 * <b>Example 1: Output</b>
	 * </p>
	 *
	 * <pre>themeVar("background-danger")</pre>
	 *
	 * <p>
	 * <b>Output:</b> The color value with which the background of values annotated with the CSS
	 * class <code>tl-danger</code> is filled.
	 * </p>
	 *
	 * @param variable
	 *        The name of the variable to be looked up. Type: String.
	 * @return The value with which the given variable is assigned in the current theme. Type: Depending on
	 *         the variable, string, color value, icon.
	 */
	@Label("Theme variable")
	@SideEffectFree
	@Unfiltered
	public static Object themeVar(@Mandatory @Name("var") Object variable) {
		return ThemeFactory.getTheme().getValue(asString(variable));
	}

	/**
	 * Returns the URL context path of the running application.
	 *
	 * @return Type: string.
	 */
	@Label("Context-Path")
	@SideEffectFree
	public static String contextPath() {
		return ServletContextService.getInstance().getServletContext().getContextPath();
	}

}
