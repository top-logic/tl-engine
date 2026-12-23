/*
 * SPDX-FileCopyrightText: 2007 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.control;

import java.io.IOException;
import java.util.Map;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.listener.EventType.Bubble;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagUtil;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.Control;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.basic.TemplateVariable;
import com.top_logic.layout.form.FormField;
import com.top_logic.layout.form.FormMember;
import com.top_logic.layout.form.I18NConstants;
import com.top_logic.layout.form.TooltipChangedListener;
import com.top_logic.layout.form.ValueInheritedListener;
import com.top_logic.layout.form.decorator.DecorateInfo;
import com.top_logic.layout.form.decorator.DecorateService;
import com.top_logic.layout.form.model.SelectFieldUtils;
import com.top_logic.layout.provider.BooleanLabelProvider;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.tooltip.OverlibTooltipFragmentGenerator;
import com.top_logic.util.Resources;

/**
 * Base class for {@link Control} implementations for {@link FormField}s that
 * automatically responds on {@link FormMember#VISIBLE_PROPERTY} and
 * {@link FormMember#IMMUTABLE_PROPERTY} property changes by repainting the
 * view.
 * 
 * @see AbstractFormFieldControlBase for a base class that does not impose
 *      constraints on the rendering in editable and immutable mode.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public abstract class AbstractFormFieldControl extends AbstractFormFieldControlBase
		implements TooltipChangedListener, ValueInheritedListener {

	private boolean hasTabIndex;
	private int tabIndex;

	protected AbstractFormFieldControl(FormField model, Map commandsByName) {
		super(model, commandsByName);
	}
	
	protected AbstractFormFieldControl(FormField model) {
		super(model);
	}

	/**
	 * Whether this control displays the tooltip of the field itself, see
	 * {@link #writeTooltip(DisplayContext, TagWriter, boolean)}. It is then repainted when the
	 * tooltip changes.
	 */
	protected boolean displaysTooltip() {
		return false;
	}

	@Override
	protected void registerListener(FormMember member) {
		super.registerListener(member);
		if (displaysTooltip()) {
			member.addListener(FormMember.TOOLTIP_PROPERTY, this);
			member.addListener(FormField.VALUE_INHERITED_PROPERTY, this);
		}
	}

	@Override
	protected void deregisterListener(FormMember member) {
		if (displaysTooltip()) {
			member.removeListener(FormField.VALUE_INHERITED_PROPERTY, this);
			member.removeListener(FormMember.TOOLTIP_PROPERTY, this);
		}
		super.deregisterListener(member);
	}

	@Override
	public Bubble handleTooltipChanged(Object sender, String oldValue, String newValue) {
		return repaintOnEvent(sender);
	}

	@Override
	public Bubble handleValueInheritedChanged(FormField sender, Boolean oldValue, Boolean newValue) {
		return repaintOnEvent(sender);
	}

	/**
	 * The text naming the inherited value of the field, for a control that has no place for
	 * displaying it. This is the {@link FormField#getPlaceholder() placeholder} of the field, or its
	 * {@link FormField#isValueInherited() inherited} value.
	 * 
	 * @return <code>null</code>, if there is no inherited value.
	 * 
	 * @see #writeTooltip(DisplayContext, TagWriter, boolean)
	 */
	protected final String getInheritedDescription() {
		FormField field = getFieldModel();
		Object value = field.isValueInherited() ? field.getValue() : field.getPlaceholder();
		String label = value instanceof Boolean inherited
			? BooleanLabelProvider.INSTANCE.getLabel(inherited)
			: SelectFieldUtils.getValueLabel(field, value);
		return label == null ? null : Resources.getInstance().getString(I18NConstants.VALUE_INHERITED__VALUE.fill(label));
	}

	/**
	 * Writes the {@link FormField#getTooltip() tooltip of the field} to the currently opened tag.
	 * 
	 * @param noValue
	 *        Whether the tag displays that the field has no value. The tooltip then also contains the
	 *        {@link #getInheritedDescription() inherited value}, which is the accessible description
	 *        of the tag, too. The same holds for a tag displaying a value that is
	 *        {@link FormField#isValueInherited() inherited}.
	 *
	 * @implNote A disabled input element does not reliably receive mouse events. While the input
	 *           element is disabled, a control must therefore write the tooltip to its top-level
	 *           element. An update that does not repaint the control does not change that element.
	 *
	 * @see #displaysTooltip()
	 */
	protected final void writeTooltip(DisplayContext context, TagWriter out, boolean noValue) throws IOException {
		FormField field = getFieldModel();
		String tooltip = StringServices.nonNull(field.getTooltip());

		String description = noValue || field.isValueInherited() ? getInheritedDescription() : null;
		if (description != null) {
			out.writeAttribute(ARIA_DESCRIPTION_ATTR, description);

			String inherited = TagUtil.encodeXML(description);
			tooltip = tooltip.isEmpty() ? inherited : tooltip + "<br/>" + inherited;
		}
		if (tooltip.isEmpty()) {
			return;
		}
		OverlibTooltipFragmentGenerator.INSTANCE.writeTooltipAttributes(context, out, tooltip,
			field.getTooltipCaption());
	}

    /**
     * This function is final to avoid problems when (Ajax-)updating the control.
     * 
     * Writing anything <em>outside</em> the control will accumulate with
     * every update.
     */
    @Override
	protected final void doInternalWrite(DisplayContext context, TagWriter out) throws IOException {
		if (getFieldModel().isVisible()) {
			writeVisible(context, out);
		} else {
			writeInvisible(context, out);
		}
	}

    /** Writes the display of this control for a visible model. */
    protected void writeVisible(DisplayContext context, TagWriter out) throws IOException {
		FormField theModel = getFieldModel();
		if (theModel.isBlocked()) {
			writeBlocked(context, out);
		} else if (theModel.isImmutable()) {
			DecorateInfo decorateInfo = DecorateService.start(context, out, theModel, MetaLabelProvider.INSTANCE);

			writeImmutable(context, out);

			DecorateService.end(context, out, theModel, decorateInfo);
		} else {
			writeEditable(context, out);
		}
	}

	/**
	 * Renders this control's {@link #getFieldModel() field} in edit mode.
	 */
	protected abstract void writeEditable(DisplayContext context, TagWriter out) throws IOException;

	/**
	 * Renders this control's {@link #getFieldModel() field} in immutable mode.
	 */
	protected abstract void writeImmutable(DisplayContext context, TagWriter out) throws IOException;

	/**
	 * Renders a replacement value for this control's
	 * {@link #getFieldModel() field}, if it's blocked.
	 */
	protected void writeBlocked(DisplayContext context, TagWriter out) throws IOException {
		writeBlocked(context, out, this, I18NConstants.BLOCKED_VALUE_TEXT);
	}
	
	/**
	 * Writes a replacement for a blocked {@link FormField}s value.
	 * 
	 * @param context 
	 *     The current context.
	 * @param out
	 *     The writer to write to.
	 * @param control 
	 *     The control that is rendered.
	 * @param substitutionKey
	 *     The I18N key that is used to lookup the substitution text.
	 */
	public static void writeBlocked(DisplayContext context, TagWriter out, AbstractFormMemberControl control,
			ResKey substitutionKey) throws IOException {
		out.beginBeginTag(SPAN);
		control.accessibleWriteControlAttributes(context, out);
		out.endBeginTag();
		final String string = context.getResources().getString(substitutionKey);
		out.writeText(string);
		out.endTag(SPAN);
	}
	
	/**
	 * Render this control's {@link #getFieldModel() field}, if it's invisible.
	 */
	protected void writeInvisible(DisplayContext context, TagWriter out) throws IOException {
		out.beginBeginTag(SPAN);
		out.writeAttribute(ID_ATTR, getID());
		out.endBeginTag();
		out.endTag(SPAN);
	}

	/**
	 * Tab index value if the control has one.
	 */
	@TemplateVariable("tabindex")
	public final Integer tabIndex() {
		if (hasTabIndex()) {
			return Integer.valueOf(getTabIndex());
		} else {
			return null;
		}
	}

	/**
	 * @see #getTabIndex()
	 */
	public boolean hasTabIndex() {
		return hasTabIndex;
	}
	
	/**
	 * The tab index attribute of this control's input element.
	 * 
	 * <p>
	 * Note: This method may only be called, if this control
	 * {@link #hasTabIndex() has a tab index set}.
	 * </p>
	 */
	public int getTabIndex() {
		assert hasTabIndex;
		return tabIndex;
	}

	/**
	 * @see #getTabIndex()
	 */
	public void setTabIndex(int tabIndex) {
		this.hasTabIndex = true;
		this.tabIndex = tabIndex;
	}

	/**
	 * @see #getTabIndex()
	 */
	public void removeTabIndex() {
		this.hasTabIndex = false;
	}

}
