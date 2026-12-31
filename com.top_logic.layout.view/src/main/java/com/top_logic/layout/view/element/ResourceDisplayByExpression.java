/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.layout.view.channel.ItemFunction;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.config.container.ConfigPart;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.Flavor;
import com.top_logic.layout.ResourceProvider;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.form.model.utility.MaskedValues;
import com.top_logic.layout.provider.MetaResourceProvider;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.table.ReactResourceCellControl;
import com.top_logic.layout.react.controlprovider.ReactControlProvider;
import com.top_logic.layout.view.channel.InputsOf;
import com.top_logic.layout.view.channel.Supplies;
import com.top_logic.layout.view.table.AbstractColumnDeclaration;
import com.top_logic.layout.view.table.ValueAsConfig;
import com.top_logic.model.annotate.ui.AnnotationValueColorProvider;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.model.annotate.ui.ValueColorProvider;
import com.top_logic.model.search.expr.ReadDenied;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.util.Resources;

/**
 * Display of an object by its icon and its label, each of which - and its color role, its CSS class
 * and its tooltip - computed by a TL-Script expression over the object.
 *
 * <p>
 * The display serves wherever an object is shown by a {@link ReactControlProvider}: as the
 * <code>nodeContent</code> of a <code>&lt;tree&gt;</code> and as the <code>display</code> of a
 * table column. Whatever the configuration does not compute, the object shows as its type
 * registers it with the {@link MetaResourceProvider} and its model colors it
 * ({@link AnnotationValueColorProvider}), so a display computing only the label keeps the icon and
 * the color of the object.
 * </p>
 *
 * <p>
 * The display follows the object it shows: a change of the object resolves label, icon, color role,
 * CSS class and tooltip again.
 * </p>
 *
 * <p>
 * Example showing a device as <i>Taster (1.1.3)</i>, marking an inactive one with the role
 * <code>warning</code>:
 * </p>
 *
 * <pre>
 * &lt;display class="com.top_logic.layout.view.element.ResourceDisplayByExpression"
 *     label="$value.get(`my:Device#name`) + ' (' + $value.get(`my:Device#address`) + ')'"
 *     role="$value.get(`my:Device#active`) ? null : 'warning'"
 * /&gt;
 * </pre>
 *
 * @implNote The display is a {@link ReactResourceCellControl} reading the parts of the display from
 *           this {@link ResourceProvider}, and its color role from this
 *           {@link ValueColorProvider}.
 */
@InApp
public class ResourceDisplayByExpression implements ReactControlProvider, ResourceProvider, ValueColorProvider {

	/**
	 * Configuration of a {@link ResourceDisplayByExpression}.
	 *
	 * <p>
	 * Each expression sees the displayed object as the variable
	 * {@value ValueAsConfig#DEFAULT_VALUE_AS}, or by the name the column holding the display gives
	 * the cell value with {@value ValueAsConfig#VALUE_AS}. A display gets no channels, so the
	 * expressions see no inputs.
	 * </p>
	 */
	public interface Config extends PolymorphicConfiguration<ResourceDisplayByExpression>, ConfigPart {

		/** Configuration name for {@link #getLabel()}. */
		String LABEL = "label";

		/** Configuration name for {@link #getIcon()}. */
		String ICON = "icon";

		/** Configuration name for {@link #getRole()}. */
		String ROLE = "role";

		/** Configuration name for {@link #getCssClass()}. */
		String CSS_CLASS = "css-class";

		/** Configuration name for {@link #getTooltip()}. */
		String TOOLTIP = "tooltip";

		/** Configuration name for {@link #getImage()}. */
		String IMAGE = "image";

		/** Configuration name for {@link #getLink()}. */
		String LINK = "link";

		@Override
		@ClassDefault(ResourceDisplayByExpression.class)
		Class<? extends ResourceDisplayByExpression> getImplementationClass();

		/**
		 * The label of the displayed object: an expression computing the text naming it.
		 *
		 * <p>
		 * The result is a text, an internationalized text written as
		 * <code>#('Text'@en, 'Text'@de)</code>, or any other value shown by its label. Unset, or
		 * where the expression yields nothing, the object shows its own label.
		 * </p>
		 */
		@Name(LABEL)
		@Supplies(value = ValueAsConfig.DEFAULT_VALUE_AS, renamedBy = ValueAsConfig.VALUE_AS)
		@InputsOf(Config.class)
		PolymorphicConfiguration<? extends ItemFunction> getLabel();

		/**
		 * The icon of the displayed object: an expression computing the icon shown before the
		 * label.
		 *
		 * <p>
		 * The result is an icon - e.g. the value of an attribute of type <code>tl.core:Icon</code> -,
		 * the text of an icon resource, e.g. <code>"css:fas fa-car-side"</code>, or image data: a
		 * value of type <code>tl.core:Binary</code> with an image content type
		 * (<code>image/...</code>) of at most 32 KB. Any other result - <code>null</code>, an empty
		 * text, data that is no image or is too large, a number, a model object, ... - counts as no
		 * icon. Unset, or where the expression yields no icon, the object shows the icon of its type.
		 * No icon at all is shown when {@link #getImage()} is switched off.
		 * </p>
		 */
		@Name(ICON)
		@Supplies(value = ValueAsConfig.DEFAULT_VALUE_AS, renamedBy = ValueAsConfig.VALUE_AS)
		@InputsOf(Config.class)
		PolymorphicConfiguration<? extends ItemFunction> getIcon();

		/**
		 * The color role of the display: an expression computing the role the object is drawn in,
		 * as a pill of that role.
		 *
		 * <p>
		 * The result is the name of a role, as the one of a column's
		 * {@link AbstractColumnDeclaration.Config#getCellRole() cell role}: <code>error</code>,
		 * <code>warning</code>, <code>success</code> and <code>info</code> mark a state,
		 * <code>brand</code> sets a value apart, <code>neutral</code> names the role without a
		 * tint (no pill), and
		 * <code>category-1</code> to <code>category-8</code> tell values apart whose meaning the
		 * application defines; a text naming no role is an error. The design system decides how a
		 * role looks in each theme. Unset, or where the expression yields nothing, the object is
		 * drawn in the color its model gives it, if any.
		 * </p>
		 *
		 * <p>
		 * The {@link #getCssClass() CSS class} next to it is the hook for the application's own
		 * stylesheet.
		 * </p>
		 *
		 * <p>
		 * The script is evaluated with the rights of the user, like the value it styles: a role computed
		 * from data the user may not read would reveal that data. Where the script reads such a value,
		 * the display is drawn as if the script yielded nothing.
		 * </p>
		 */
		@Name(ROLE)
		@Supplies(value = ValueAsConfig.DEFAULT_VALUE_AS, renamedBy = ValueAsConfig.VALUE_AS)
		@InputsOf(Config.class)
		PolymorphicConfiguration<? extends ItemFunction> getRole();

		/**
		 * The CSS class of the display: an expression computing the class put on the display of the
		 * object, a hook for the application's own stylesheet.
		 *
		 * <p>
		 * The result becomes the class as the result of a column's
		 * {@link AbstractColumnDeclaration.Config#getCellClass() cell class} does: nothing or an
		 * empty string gives the display no class, a list all of its members, any other value its
		 * text. Unset, the display carries the class the type of the object gives it. The display
		 * is colored by its {@link #getRole() role}.
		 * </p>
		 *
		 * <p>
		 * The script is evaluated with the rights of the user, like the value it styles: a class computed
		 * from data the user may not read would reveal that data. Where the script reads such a value,
		 * the display gets no class.
		 * </p>
		 */
		@Name(CSS_CLASS)
		@Supplies(value = ValueAsConfig.DEFAULT_VALUE_AS, renamedBy = ValueAsConfig.VALUE_AS)
		@InputsOf(Config.class)
		PolymorphicConfiguration<? extends ItemFunction> getCssClass();

		/**
		 * The tooltip of the display: an expression computing what the user reads when pointing at
		 * the object.
		 *
		 * <p>
		 * The result is a text, an internationalized text, HTML, or any other value shown by its
		 * label; nothing at all leaves the display without a tooltip. Unset, the display shows the
		 * tooltip the type of the object gives it. Markup in a text is shown as text. HTML is the
		 * result of an HTML literal <code>{{{ … }}}</code>, which the HTML safety check of the
		 * application must accept.
		 * </p>
		 */
		@Name(TOOLTIP)
		@Supplies(value = ValueAsConfig.DEFAULT_VALUE_AS, renamedBy = ValueAsConfig.VALUE_AS)
		@InputsOf(Config.class)
		PolymorphicConfiguration<? extends ItemFunction> getTooltip();

		/**
		 * Whether the icon of the displayed object is shown before its label.
		 */
		@Name(IMAGE)
		@BooleanDefault(true)
		boolean getImage();

		/**
		 * Whether the display leads to the place the application shows the object at.
		 *
		 * <p>
		 * A display computing the parts of an object is mostly the object's own place in the view -
		 * a node of a tree, the tree column of a tree table - where a click selects the object, and
		 * a link leaving the view on that click is in the way. A display of an object a row merely
		 * points to switches the link on.
		 * </p>
		 */
		@Name(LINK)
		boolean getLink();

	}

	private final ItemFunction _label;

	private final ItemFunction _icon;

	private final ItemFunction _role;

	private final ItemFunction _cssClass;

	private final ItemFunction _tooltip;

	private final boolean _useImage;

	private final boolean _useLink;

	/**
	 * Creates a {@link ResourceDisplayByExpression} from configuration.
	 *
	 * @param context
	 *        The context the display is instantiated in.
	 * @param config
	 *        The expressions computing the parts of the display.
	 */
	@CalledByReflection
	public ResourceDisplayByExpression(InstantiationContext context, Config config) {
		_label = context.getInstance(config.getLabel());
		_icon = context.getInstance(config.getIcon());
		_role = context.getInstance(config.getRole());
		_cssClass = context.getInstance(config.getCssClass());
		_tooltip = context.getInstance(config.getTooltip());
		_useImage = config.getImage();
		_useLink = config.getLink();
	}

	@Override
	public ReactControl createControl(ReactContext context, Object model) {
		return new ReactResourceCellControl(context, model, this, _useImage, true, _useLink);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The label the {@link Config#getLabel() label expression} computes, the object's own where it
	 * computes nothing, the {@link MaskedValues#placeholder()} where it reads a value the user must
	 * not read ({@link ReadDenied}).
	 * </p>
	 */
	@Override
	public String getLabel(Object object) {
		if (_label != null && object != null) {
			Object result = ReadDenied.orElseGet(() -> _label.apply(InputValues.NONE, object),
				MaskedValues::placeholder);
			if (result != null) {
				return result instanceof ResKey key ? Resources.getInstance().getString(key)
					: SearchExpression.asString(result);
			}
		}
		return MetaResourceProvider.INSTANCE.getLabel(object);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The icon the {@link Config#getIcon() icon expression} computes, the object's own where it
	 * computes none or reads a value the user must not read ({@link ReadDenied}).
	 * </p>
	 */
	@Override
	public ThemeImage getImage(Object object, Flavor flavor) {
		if (_icon != null && object != null) {
			Object result = ReadDenied.orElse(() -> _icon.apply(InputValues.NONE, object), null);
			ThemeImage icon = ThemeImage.fromValue(result);
			if (icon != null) {
				return icon;
			}
		}
		return MetaResourceProvider.INSTANCE.getImage(object, flavor);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The class the {@link Config#getCssClass() CSS class expression} computes, {@code null} where
	 * it computes none or reads a value the user must not read ({@link ReadDenied}).
	 * </p>
	 */
	@Override
	public String getCssClass(Object object) {
		if (_cssClass == null) {
			return MetaResourceProvider.INSTANCE.getCssClass(object);
		}
		return ReadDenied.orElse(
			() -> AbstractColumnDeclaration.cssClass(_cssClass.apply(InputValues.NONE, object)), null);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The text the {@link Config#getTooltip() tooltip expression} computes, written as HTML with a
	 * line break for each line break of the text, {@code null} where it computes nothing, the
	 * {@link MaskedValues#placeholder()} where it reads a value the user must not read
	 * ({@link ReadDenied}).
	 * </p>
	 */
	@Override
	public String getTooltip(Object object) {
		if (_tooltip == null) {
			return MetaResourceProvider.INSTANCE.getTooltip(object);
		}
		Object result = ReadDenied.orElseGet(() -> _tooltip.apply(InputValues.NONE, object), MaskedValues::placeholder);
		return AbstractColumnDeclaration.tooltipHtml(result);
	}

	/**
	 * {@inheritDoc}
	 *
	 * <p>
	 * The role the {@link Config#getRole() role expression} computes, the color the model gives
	 * the object where it computes none or reads a value the user must not read
	 * ({@link ReadDenied}).
	 * </p>
	 */
	@Override
	public ValueColor colorOf(Object value) {
		if (_role != null && value != null) {
			Object result = ReadDenied.orElse(() -> _role.apply(InputValues.NONE, value), null);
			ValueColor color = AbstractColumnDeclaration.valueColor(result);
			if (color != null) {
				return color;
			}
		}
		return AnnotationValueColorProvider.INSTANCE.colorOf(value);
	}

	@Override
	public String getType(Object object) {
		return MetaResourceProvider.INSTANCE.getType(object);
	}

	@Override
	public String getLink(DisplayContext context, Object object) {
		return MetaResourceProvider.INSTANCE.getLink(context, object);
	}

}
