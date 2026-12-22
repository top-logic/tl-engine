/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.theme;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedConfiguration;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.UICategory;
import com.top_logic.basic.xml.TagUtil;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.gui.DesignTokenKind;
import com.top_logic.knowledge.wrap.person.PersonalConfiguration;
import com.top_logic.layout.react.resource.ClientResources;
import com.top_logic.mig.html.HTMLConstants;

/**
 * Registry of the available UI themes and the source of the active theme's design tokens.
 *
 * <p>
 * A theme is a named set of {@link ThemeToken design tokens} (CSS custom properties) with optional
 * inheritance. This service resolves the inheritance, emits every theme as a CSS block scoped by
 * the {@link #THEME_ATTRIBUTE} of the {@code html} element, and keeps the theme a user selected.
 * </p>
 *
 * <p>
 * An {@link UITheme.Config#isAbstract() abstract} theme only hands its tokens down to the themes
 * extending it: it is neither offered for selection nor emitted as a block of its own.
 * </p>
 *
 * <p>
 * A user who has selected no theme sees the one answering the operating system's appearance
 * preference. The theme in effect is always the one named by the {@link #THEME_ATTRIBUTE}.
 * </p>
 *
 * @implNote The operating system's preference is evaluated on the client, by the script written by
 *           {@link #writeThemeScript(TagWriter)}.
 */
@Label("UI themes")
@ServiceCategory.Of(UICategory.class)
public class UIThemeService extends ConfiguredManagedClass<UIThemeService.Config> {

	/** {@link PersonalConfiguration} key storing the user's selected theme id. */
	public static final String PERSONAL_THEME_KEY = "react.theme";

	/** {@link PersonalConfiguration} key storing the user's selected density. */
	public static final String PERSONAL_DENSITY_KEY = "react.density";

	/** Attribute of the {@code html} element naming the theme in effect. */
	public static final String THEME_ATTRIBUTE = "data-theme";

	/**
	 * Attribute of the {@code html} element marking the page as following the operating system's
	 * appearance preference.
	 *
	 * @see #SYSTEM_MODE
	 */
	public static final String THEME_MODE_ATTRIBUTE = "data-theme-mode";

	/**
	 * Attribute of the {@code html} element naming the appearance mode of the design system,
	 * {@code light} or {@code dark}. Follows the {@link ColorScheme} of the theme in effect; read by
	 * the design system's {@code tokens.css}.
	 */
	public static final String DS_MODE_ATTRIBUTE = "data-tl-mode";

	/**
	 * Attribute of the {@code html} element naming the density of the design system, {@code normal}
	 * or {@code compact}. The server writes the density the user has selected into the first HTML
	 * (see {@link #writeDensityAttribute(TagWriter)}); the page script sets the
	 * {@link #getDefaultDensity() default density} unless the page carries it already.
	 */
	public static final String DS_DENSITY_ATTRIBUTE = "data-tl-density";

	/** Value of {@link #DS_DENSITY_ATTRIBUTE} for the regular layout. */
	public static final String DS_DENSITY_NORMAL = "normal";

	/** Value of {@link #DS_DENSITY_ATTRIBUTE} for the dense layout. */
	public static final String DS_DENSITY_COMPACT = "compact";

	/** Value of {@link #THEME_MODE_ATTRIBUTE} while the page follows the operating system. */
	public static final String SYSTEM_MODE = "system";

	/** Name of the global object through which the client switches the theme. */
	public static final String CLIENT_API = "tlTheme";

	/**
	 * Name of the {@link #CLIENT_API} function that follows the operating system's appearance
	 * preference.
	 */
	public static final String FOLLOW_SYSTEM_FUNCTION = "followSystem";

	/**
	 * Name of the {@link #CLIENT_API} function that puts the theme with a given id into effect.
	 */
	public static final String SELECT_FUNCTION = "select";

	/**
	 * Name of the {@link #CLIENT_API} function that puts the density with a given name,
	 * {@link #DS_DENSITY_NORMAL} or {@link #DS_DENSITY_COMPACT}, into effect at once.
	 */
	public static final String DENSITY_FUNCTION = "density";

	/**
	 * Name of the {@link #CLIENT_API} function that holds the page in one appearance mode,
	 * {@code light} or {@code dark}, whatever theme is selected, or releases the page again when
	 * called with {@code null}.
	 *
	 * <p>
	 * A page whose components render in a single color scheme of their own (e.g. a component
	 * library styled with a light theme only) calls it, so that no part of the page switches to the
	 * other mode. While the page is held in a mode, a selected theme of the other color scheme is
	 * represented by the {@link #getModeTheme(ColorScheme) theme of the held mode}; the selection
	 * itself is kept, and comes back into effect when the page is released.
	 * </p>
	 */
	public static final String LOCK_MODE_FUNCTION = "lockMode";

	private static final String CSS_TYPE = "text/css";

	/**
	 * Configuration of {@link UIThemeService}.
	 */
	public interface Config extends ConfiguredManagedClass.Config<UIThemeService> {

		/** Configuration name for {@link #getDefaultTheme()}. */
		String DEFAULT_THEME = "default-theme";

		/**
		 * The registered themes, keyed by id, contributed across modules.
		 */
		@Name("themes")
		@Key(NamedConfiguration.NAME_ATTRIBUTE)
		Map<String, UITheme.Config> getThemes();

		/**
		 * Id of the theme in effect wherever nothing else names one: the appearance of a page whose
		 * script did not run, and the answer to an appearance preference of the operating system no
		 * theme is marked for.
		 */
		@Name(DEFAULT_THEME)
		@StringDefault("default")
		String getDefaultTheme();

		/** Configuration name for {@link #getDefaultDensity()}. */
		String DEFAULT_DENSITY = "default-density";

		/**
		 * The density in effect for a user who has not selected one,
		 * {@value UIThemeService#DS_DENSITY_NORMAL} or {@value UIThemeService#DS_DENSITY_COMPACT}.
		 *
		 * <p>
		 * It holds on every device, and on the pages shown before the login. A user chooses another
		 * one in the user menu.
		 * </p>
		 */
		@Name(DEFAULT_DENSITY)
		@StringDefault(DS_DENSITY_NORMAL)
		String getDefaultDensity();

	}

	private final Map<String, UITheme> _themes;

	private final List<UITheme> _selectableThemes;

	private final String _defaultTheme;

	private final String _defaultDensity;

	private final Map<ColorScheme, UITheme> _systemThemes;

	/**
	 * Creates a {@link UIThemeService} from configuration.
	 *
	 * @param context
	 *        The instantiation context for error reporting.
	 * @param config
	 *        The service configuration.
	 */
	@CalledByReflection
	public UIThemeService(InstantiationContext context, Config config) {
		super(context, config);
		_themes = resolve(context, config.getThemes());
		_defaultTheme = config.getDefaultTheme();
		UITheme defaultTheme = _themes.get(_defaultTheme);
		if (defaultTheme == null) {
			context.error("Default theme '" + _defaultTheme + "' is not defined.");
		} else if (defaultTheme.isAbstract()) {
			context.error("Default theme '" + _defaultTheme + "' is abstract.");
		}
		_selectableThemes = selectableThemes(_themes.values());
		_systemThemes = systemThemes(context, _themes.values());
		_defaultDensity = defaultDensity(context, config.getDefaultDensity());
	}

	private static String defaultDensity(InstantiationContext context, String density) {
		if (isDensity(density)) {
			return density;
		}
		context.error("Invalid value '" + density + "' of '" + Config.DEFAULT_DENSITY + "', expected '"
			+ DS_DENSITY_NORMAL + "' or '" + DS_DENSITY_COMPACT + "'.");
		return DS_DENSITY_NORMAL;
	}

	private static Map<ColorScheme, UITheme> systemThemes(InstantiationContext context, Collection<UITheme> themes) {
		Map<ColorScheme, UITheme> result = new EnumMap<>(ColorScheme.class);
		for (UITheme theme : themes) {
			if (!theme.isSystemDefault()) {
				continue;
			}
			if (theme.isAbstract()) {
				context.error("Theme '" + theme.getId()
					+ "' is abstract and cannot answer the preference of the operating system.");
				continue;
			}
			ColorScheme scheme = theme.getColorScheme();
			UITheme clash = result.put(scheme, theme);
			if (clash != null) {
				context.error("Themes '" + clash.getId() + "' and '" + theme.getId()
					+ "' both answer the '" + scheme.cssKeyword() + "' preference of the operating system.");
			}
		}
		return result;
	}

	private static List<UITheme> selectableThemes(Collection<UITheme> themes) {
		List<UITheme> result = new ArrayList<>();
		for (UITheme theme : themes) {
			if (!theme.isAbstract()) {
				result.add(theme);
			}
		}
		return Collections.unmodifiableList(result);
	}

	/**
	 * The registered themes, including the {@link UITheme#isAbstract() abstract} ones.
	 *
	 * @see #getSelectableThemes()
	 */
	public Collection<UITheme> getThemes() {
		return _themes.values();
	}

	/**
	 * The registered themes a user can select, i.e. all but the {@link UITheme#isAbstract()
	 * abstract} ones.
	 */
	public List<UITheme> getSelectableThemes() {
		return _selectableThemes;
	}

	/**
	 * Whether the given id names a theme a user can select.
	 *
	 * @param themeId
	 *        The theme id to check.
	 * @return Whether a theme with the given id is registered and is not
	 *         {@link UITheme#isAbstract() abstract}.
	 */
	public boolean isSelectable(String themeId) {
		UITheme theme = _themes.get(themeId);
		return theme != null && !theme.isAbstract();
	}

	/**
	 * The id of the default theme.
	 */
	public String getDefaultThemeId() {
		return _defaultTheme;
	}

	/**
	 * The id of the theme the current user has selected, or {@code null} if none is stored.
	 *
	 * <p>
	 * A stored id naming no {@link #isSelectable(String) selectable} theme counts as none, so a
	 * theme dropped from the configuration or made abstract leaves the user following the operating
	 * system again.
	 * </p>
	 */
	public String getSelectedThemeId() {
		PersonalConfiguration pc = PersonalConfiguration.getPersonalConfiguration();
		if (pc != null) {
			Object stored = pc.getJSONValue(PERSONAL_THEME_KEY);
			if (stored instanceof String && isSelectable((String) stored)) {
				return (String) stored;
			}
		}
		return null;
	}

	/**
	 * Stores the given theme id as the current user's selection.
	 *
	 * @param themeId
	 *        The selected theme id, or {@code null} to drop the selection and follow the operating
	 *        system again. An id naming no {@link #isSelectable(String) selectable} theme is
	 *        ignored.
	 */
	public void setSelectedThemeId(String themeId) {
		if (themeId != null && !isSelectable(themeId)) {
			return;
		}
		PersonalConfiguration pc = PersonalConfiguration.getPersonalConfiguration();
		if (pc != null) {
			pc.setJSONValue(PERSONAL_THEME_KEY, themeId);
			PersonalConfiguration.storePersonalConfiguration();
		}
	}

	/**
	 * The density the current user has selected, {@link #DS_DENSITY_NORMAL} or
	 * {@link #DS_DENSITY_COMPACT}.
	 *
	 * <p>
	 * Without a stored selection - or without a personal configuration to store one in - the
	 * density is the {@link #getDefaultDensity() default density}.
	 * </p>
	 */
	public String getSelectedDensity() {
		PersonalConfiguration pc = PersonalConfiguration.getPersonalConfiguration();
		return densityOf(pc == null ? null : pc.getJSONValue(PERSONAL_DENSITY_KEY));
	}

	/**
	 * Stores the given density as the current user's selection.
	 *
	 * @param density
	 *        {@link #DS_DENSITY_NORMAL} or {@link #DS_DENSITY_COMPACT}; any other value is ignored.
	 */
	public void setSelectedDensity(String density) {
		if (!isDensity(density)) {
			return;
		}
		PersonalConfiguration pc = PersonalConfiguration.getPersonalConfiguration();
		if (pc != null) {
			pc.setJSONValue(PERSONAL_DENSITY_KEY, density);
			PersonalConfiguration.storePersonalConfiguration();
		}
	}

	/**
	 * The density a stored value stands for.
	 *
	 * @param stored
	 *        The value read from the personal configuration, possibly {@code null}.
	 * @return The stored value if it is one of the densities (see {@link #isDensity(String)}), else
	 *         the {@link #getDefaultDensity() default density}.
	 */
	public String densityOf(Object stored) {
		return stored instanceof String && isDensity((String) stored) ? (String) stored : _defaultDensity;
	}

	/**
	 * The density in effect for a user who has selected none.
	 *
	 * @see Config#getDefaultDensity()
	 */
	public String getDefaultDensity() {
		return _defaultDensity;
	}

	/**
	 * Whether the given name is one of the densities the UI offers, {@link #DS_DENSITY_NORMAL} or
	 * {@link #DS_DENSITY_COMPACT}.
	 *
	 * @param density
	 *        The name to check, possibly {@code null}.
	 */
	public static boolean isDensity(String density) {
		return DS_DENSITY_NORMAL.equals(density) || DS_DENSITY_COMPACT.equals(density);
	}

	/**
	 * Writes {@link #DS_DENSITY_ATTRIBUTE} with the density the current user has selected.
	 *
	 * <p>
	 * Written into the {@code html} start tag of the first HTML, so that the page is dense from its
	 * first paint and nothing jumps when the script has run.
	 * </p>
	 *
	 * @param out
	 *        The writer of the {@code html} start tag.
	 */
	public void writeDensityAttribute(TagWriter out) {
		out.writeAttribute(DS_DENSITY_ATTRIBUTE, getSelectedDensity());
	}

	/**
	 * The theme with the given id.
	 *
	 * @param id
	 *        The id of a registered theme.
	 * @return The theme, or {@code null} if no theme with that id is registered.
	 */
	public UITheme getTheme(String id) {
		return _themes.get(id);
	}

	/**
	 * Writes {@link #DS_MODE_ATTRIBUTE} for the given theme.
	 *
	 * @param out
	 *        The writer of the {@code html} start tag.
	 * @param theme
	 *        The theme in effect.
	 */
	public void writeModeAttribute(TagWriter out, UITheme theme) {
		out.writeAttribute(DS_MODE_ATTRIBUTE, theme.getColorScheme().cssKeyword());
	}

	/**
	 * The theme answering the given appearance preference of the operating system.
	 *
	 * @param scheme
	 *        The scheme the operating system asks for.
	 * @return The theme marked as the system default for that scheme, or the default theme if none
	 *         is marked.
	 */
	public UITheme getSystemTheme(ColorScheme scheme) {
		UITheme marked = _systemThemes.get(scheme);
		return marked != null ? marked : _themes.get(_defaultTheme);
	}

	/**
	 * The theme representing the given color scheme while the page is held in that appearance mode
	 * (see {@link #LOCK_MODE_FUNCTION}).
	 *
	 * @param scheme
	 *        The color scheme the page is held in.
	 * @return The {@link #getSystemTheme(ColorScheme) theme answering} that appearance preference of
	 *         the operating system if it has the given scheme, else the first
	 *         {@link #getSelectableThemes() selectable} theme with that scheme, or {@code null} if no
	 *         such theme has it.
	 */
	public UITheme getModeTheme(ColorScheme scheme) {
		UITheme system = getSystemTheme(scheme);
		if (system != null && system.getColorScheme() == scheme) {
			return system;
		}
		for (UITheme theme : _selectableThemes) {
			if (theme.getColorScheme() == scheme) {
				return theme;
			}
		}
		return null;
	}

	/**
	 * Whether following the operating system makes a difference, i.e. whether the light and the
	 * dark appearance preference are answered by different themes.
	 */
	public boolean offersSystemThemes() {
		return getSystemTheme(ColorScheme.LIGHT) != getSystemTheme(ColorScheme.DARK);
	}

	/**
	 * Writes a {@code <style>} element defining every {@link #getSelectableThemes() selectable}
	 * theme as a block of CSS custom properties scoped by the {@link #THEME_ATTRIBUTE}, each
	 * declaring the {@code color-scheme} of its appearance. The default theme is additionally bound
	 * to {@code :root}, which is the appearance of a page whose script did not run.
	 *
	 * <p>
	 * The blocks belong to the CSS cascade layer {@value ClientResources#ENGINE_LAYER} of the
	 * engine's styles, so that a component library and the application override a token by a rule
	 * of their own, whatever its position in the page.
	 * </p>
	 *
	 * <p>
	 * An abstract theme gets no block: no page is ever put into it, and its tokens are part of the
	 * blocks of the themes extending it.
	 * </p>
	 *
	 * @param out
	 *        The writer of the HTML {@code <head>}.
	 * @throws IOException
	 *         If writing fails.
	 */
	public void writeThemeStyles(TagWriter out) throws IOException {
		out.beginBeginTag(HTMLConstants.STYLE_ELEMENT);
		out.writeAttribute(HTMLConstants.TYPE_ATTR, CSS_TYPE);
		out.endBeginTag();
		out.writeContent("@layer ");
		out.writeContent(ClientResources.ENGINE_LAYER);
		out.writeContent("{");
		for (UITheme theme : _selectableThemes) {
			out.writeContent(selector(theme.getId()));
			out.writeContent("{");
			out.writeContent("color-scheme:");
			out.writeContent(theme.getColorScheme().cssKeyword());
			out.writeContent(";");
			for (Map.Entry<String, String> token : theme.getTokens().entrySet()) {
				out.writeContent("--");
				out.writeContent(token.getKey());
				out.writeContent(":");
				out.writeContent(token.getValue());
				out.writeContent(";");
			}
			out.writeContent("}");
		}
		out.writeContent("}");
		out.endTag(HTMLConstants.STYLE_ELEMENT);
	}

	private String selector(String themeId) {
		String scoped = "[" + THEME_ATTRIBUTE + "=\"" + themeId + "\"]";
		return themeId.equals(_defaultTheme) ? ":root, " + scoped : scoped;
	}

	/**
	 * Writes the {@code <script>} element defining the {@link #CLIENT_API} object and puts the
	 * theme in effect.
	 *
	 * <p>
	 * The script names the theme in effect in the {@link #THEME_ATTRIBUTE} of the {@code html}
	 * element and its appearance mode in the {@link #DS_MODE_ATTRIBUTE}. Its
	 * {@link #FOLLOW_SYSTEM_FUNCTION} evaluates the operating system's appearance preference, marks
	 * the page with the {@link #THEME_MODE_ATTRIBUTE} and re-evaluates the preference whenever the
	 * operating system changes it; its {@link #SELECT_FUNCTION} drops that marker and puts the theme
	 * with the given id into effect. An element carrying no {@link #THEME_ATTRIBUTE} yet - a page
	 * rendered for a user who has selected no theme - follows the operating system.
	 * </p>
	 *
	 * <p>
	 * Its {@link #DENSITY_FUNCTION} puts the given density into the {@link #DS_DENSITY_ATTRIBUTE} at
	 * once; the tokens, and what the controls measure from them, follow without a reload.
	 * </p>
	 *
	 * <p>
	 * Its {@link #LOCK_MODE_FUNCTION} holds the page in one appearance mode: the
	 * {@link #DS_MODE_ATTRIBUTE} names that mode, and a requested theme of the other color scheme is
	 * represented by the {@link #getModeTheme(ColorScheme) theme of the held mode}. The requested
	 * theme is remembered, so that releasing the page puts it back into effect.
	 * </p>
	 *
	 * <p>
	 * Written as the first script of the {@code head}, so that the theme is in effect before the
	 * first paint.
	 * </p>
	 *
	 * @param out
	 *        The writer of the HTML {@code <head>}.
	 * @throws IOException
	 *         If writing fails.
	 */
	public void writeThemeScript(TagWriter out) throws IOException {
		String themeAttr = jsString(THEME_ATTRIBUTE);
		String modeAttr = jsString(THEME_MODE_ATTRIBUTE);
		String systemMode = jsString(SYSTEM_MODE);
		String darkQuery = jsString("(prefers-color-scheme: " + ColorScheme.DARK.cssKeyword() + ")");
		String lightTheme = jsString(getSystemTheme(ColorScheme.LIGHT).getId());
		String darkTheme = jsString(getSystemTheme(ColorScheme.DARK).getId());
		String dsModeAttr = jsString(DS_MODE_ATTRIBUTE);
		String dsDensityAttr = jsString(DS_DENSITY_ATTRIBUTE);
		String dsDensityDefault = jsString(_defaultDensity);
		String lightMode = jsString(ColorScheme.LIGHT.cssKeyword());

		out.beginScript();
		out.writeScript("(function() {");
		out.writeScript("var html = document.documentElement;");
		out.writeScript("var dark = window.matchMedia(" + darkQuery + ");");
		// The color scheme of each theme, so that selecting a theme also names the design system's mode.
		out.writeScript("var modes = {");
		boolean first = true;
		for (UITheme theme : _selectableThemes) {
			out.writeScript((first ? "" : ",") + jsString(theme.getId()) + ": "
				+ jsString(theme.getColorScheme().cssKeyword()));
			first = false;
		}
		out.writeScript("};");
		// The theme representing each color scheme while the page is held in that mode.
		out.writeScript("var modeThemes = {");
		first = true;
		for (ColorScheme scheme : ColorScheme.values()) {
			UITheme modeTheme = getModeTheme(scheme);
			if (modeTheme == null) {
				continue;
			}
			out.writeScript((first ? "" : ",") + jsString(scheme.cssKeyword()) + ": " + jsString(modeTheme.getId()));
			first = false;
		}
		out.writeScript("};");
		// The theme requested by the selection or the operating system, and the mode the page is held in.
		out.writeScript("var requested = html.getAttribute(" + themeAttr + ");");
		out.writeScript("var locked = null;");
		out.writeScript("function apply() {");
		out.writeScript("var id = requested;");
		out.writeScript("if (locked && modes[id] !== locked && modeThemes[locked]) {");
		out.writeScript("id = modeThemes[locked];");
		out.writeScript("}");
		out.writeScript("html.setAttribute(" + themeAttr + ", id);");
		out.writeScript("html.setAttribute(" + dsModeAttr + ", locked || modes[id] || " + lightMode + ");");
		out.writeScript("}");
		out.writeScript("var api = {");
		out.writeScript(FOLLOW_SYSTEM_FUNCTION + ": function() {");
		out.writeScript("html.setAttribute(" + modeAttr + ", " + systemMode + ");");
		out.writeScript("requested = dark.matches ? " + darkTheme + " : " + lightTheme + ";");
		out.writeScript("apply();");
		out.writeScript("},");
		out.writeScript(SELECT_FUNCTION + ": function(id) {");
		out.writeScript("html.removeAttribute(" + modeAttr + ");");
		out.writeScript("requested = id;");
		out.writeScript("apply();");
		out.writeScript("},");
		out.writeScript(DENSITY_FUNCTION + ": function(value) {");
		out.writeScript("html.setAttribute(" + dsDensityAttr + ", value);");
		out.writeScript("},");
		out.writeScript(LOCK_MODE_FUNCTION + ": function(mode) {");
		out.writeScript("locked = mode || null;");
		out.writeScript("apply();");
		out.writeScript("}");
		out.writeScript("};");
		out.writeScript("dark.addEventListener('change', function() {");
		out.writeScript("if (html.getAttribute(" + modeAttr + ") === " + systemMode + ") {");
		out.writeScript("api." + FOLLOW_SYSTEM_FUNCTION + "();");
		out.writeScript("}");
		out.writeScript("});");
		out.writeScript("window." + CLIENT_API + " = api;");
		out.writeScript("if (!html.hasAttribute(" + dsDensityAttr + ")) {");
		out.writeScript("html.setAttribute(" + dsDensityAttr + ", " + dsDensityDefault + ");");
		out.writeScript("}");
		out.writeScript("if (requested === null) {");
		out.writeScript("api." + FOLLOW_SYSTEM_FUNCTION + "();");
		out.writeScript("}");
		out.writeScript("})();");
		out.endScript();
	}

	private static String jsString(String value) {
		StringBuilder buffer = new StringBuilder();
		TagUtil.writeJsString(buffer, value);
		return buffer.toString();
	}

	private static Map<String, UITheme> resolve(InstantiationContext context, Map<String, UITheme.Config> configs) {
		Map<String, UITheme> result = new LinkedHashMap<>();
		for (String id : configs.keySet()) {
			resolveTheme(context, id, configs, result, new HashSet<>());
		}
		return result;
	}

	private static UITheme resolveTheme(InstantiationContext context, String id, Map<String, UITheme.Config> configs,
			Map<String, UITheme> result, Set<String> active) {
		UITheme resolved = result.get(id);
		if (resolved != null) {
			return resolved;
		}
		UITheme.Config config = configs.get(id);
		if (config == null) {
			context.error("Unknown theme '" + id + "' referenced by 'extends'.");
			return null;
		}
		if (!active.add(id)) {
			context.error("Cyclic theme inheritance at '" + id + "'.");
			return null;
		}

		Map<String, String> tokens = new LinkedHashMap<>();
		Map<String, DesignTokenKind> kinds = new LinkedHashMap<>();
		ColorScheme inheritedScheme = null;
		String parent = config.getExtends();
		if (!StringServices.isEmpty(parent)) {
			UITheme parentTheme = resolveTheme(context, parent, configs, result, active);
			if (parentTheme != null) {
				tokens.putAll(parentTheme.getTokens());
				kinds.putAll(parentTheme.getTokenKinds());
				inheritedScheme = parentTheme.getColorScheme();
			}
		}
		Map<String, ThemeToken<?>> own = new LinkedHashMap<>();
		for (Map.Entry<String, ThemeToken.Config<?>> entry : config.getTokens().entrySet()) {
			ThemeToken<?> token = context.getInstance(entry.getValue());
			if (token != null) {
				tokens.put(entry.getKey(), token.cssValue());
				own.put(entry.getKey(), token);
			}
		}
		resolveKinds(context, id, own, tokens, kinds);

		active.remove(id);
		ColorScheme scheme = config.getColorScheme();
		if (scheme == null) {
			scheme = inheritedScheme != null ? inheritedScheme : ColorScheme.LIGHT;
		}
		UITheme theme = new UITheme(id, config.getLabel(), config.getIcon(), scheme, config.isSystemDefault(),
			config.isAbstract(), tokens, kinds);
		result.put(id, theme);
		return theme;
	}

	/**
	 * Enters the kind of each of a theme's own tokens into the theme's kind map.
	 *
	 * @param context
	 *        The context reporting a token that names no token, or a cycle of such names.
	 * @param themeId
	 *        The id of the theme whose tokens are resolved, for error reporting.
	 * @param own
	 *        The theme's own tokens, keyed by name.
	 * @param tokens
	 *        The theme's resolved token values, the theme's own ones and the inherited ones.
	 * @param kinds
	 *        The kinds resolved so far, the inherited ones on entry. A token whose kind cannot be
	 *        resolved is dropped, so that it is not taken for the inherited one it overrides.
	 */
	private static void resolveKinds(InstantiationContext context, String themeId, Map<String, ThemeToken<?>> own,
			Map<String, String> tokens, Map<String, DesignTokenKind> kinds) {
		for (String name : own.keySet()) {
			DesignTokenKind kind = kindOf(context, themeId, name, own, tokens, kinds, new HashSet<>());
			if (kind != null) {
				kinds.put(name, kind);
			} else {
				kinds.remove(name);
			}
		}
	}

	/**
	 * The kind of the token with the given name, following the chain of
	 * {@link ThemeToken#aliasedToken() names} a token aliasing another one starts.
	 *
	 * @param visiting
	 *        The names currently being followed, to stop a cycle of them.
	 * @return The kind, or <code>null</code> if the chain ends in a name no token answers, or in a
	 *         cycle. Both are reported to the given context.
	 */
	private static DesignTokenKind kindOf(InstantiationContext context, String themeId, String name,
			Map<String, ThemeToken<?>> own, Map<String, String> tokens, Map<String, DesignTokenKind> kinds,
			Set<String> visiting) {
		ThemeToken<?> token = own.get(name);
		if (token == null) {
			// A token of the extended theme, whose kind is resolved there.
			return kinds.get(name);
		}
		String ref = token.aliasedToken();
		if (ref == null) {
			return token.kind();
		}
		if (!visiting.add(name)) {
			context.error("Token '" + name + "' of theme '" + themeId + "' refers to itself through '" + ref + "'.");
			return null;
		}
		try {
			if (!tokens.containsKey(ref)) {
				context.error(
					"Token '" + name + "' of theme '" + themeId + "' refers to the undefined token '" + ref + "'.");
				return null;
			}
			return kindOf(context, themeId, ref, own, tokens, kinds, visiting);
		} finally {
			visiting.remove(name);
		}
	}

	/**
	 * The singleton {@link UIThemeService}.
	 */
	public static UIThemeService getInstance() {
		return Module.INSTANCE.getImplementationInstance();
	}

	/**
	 * Module for {@link UIThemeService}.
	 */
	public static final class Module extends TypedRuntimeModule<UIThemeService> {

		/** Singleton instance. */
		public static final Module INSTANCE = new Module();

		private Module() {
			// Singleton.
		}

		@Override
		public Class<UIThemeService> getImplementation() {
			return UIThemeService.class;
		}

	}

}
