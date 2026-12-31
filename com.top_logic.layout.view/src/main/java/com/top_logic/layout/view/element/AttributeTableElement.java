/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.List;
import java.util.function.Function;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.TypeIcon;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewRef;
import com.top_logic.layout.view.ViewRefFormat;
import com.top_logic.layout.view.form.AttributeRowSetBinding;
import com.top_logic.layout.view.form.FormModel;
import com.top_logic.layout.view.form.RowEditPolicy;
import com.top_logic.layout.view.form.RowSetTableControl;
import com.top_logic.layout.view.table.ColumnDeclaration;
import com.top_logic.layout.view.table.ColumnDeclarations;
import com.top_logic.layout.view.table.ColumnsConfig;
import com.top_logic.layout.view.table.OfferColumnsConfig;
import com.top_logic.layout.view.table.RowAsConfig;
import com.top_logic.layout.view.table.RowClassConfig;
import com.top_logic.layout.view.table.RowFunction;
import com.top_logic.layout.view.table.RowRoleConfig;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.TableId;
import com.top_logic.table.impl.PersonalConfigViewStateStore;

/**
 * Declarative {@link UIElement} that creates a {@link RowSetTableControl} showing the values of a
 * reference attribute as a table within a form.
 *
 * <p>
 * Must be nested inside a {@link FormElement}. Parses an {@code <attribute-table>} configuration
 * element with an {@code attribute} reference and an optional {@code <columns>} child containing
 * {@code <column>} elements. Without columns, the table shows the
 * {@link ColumnDeclarations#defaultColumns(com.top_logic.model.TLStructuredTypePart, com.top_logic.model.TLStructuredType)
 * default columns} of the reference: those it names in its <code>&lt;main-properties&gt;</code>
 * annotation, else those of the type of its values.
 * </p>
 *
 * <p>
 * The column selection of the table offers the remaining attributes of the type of the values, and
 * the type of the value where it can be one of several, see {@link Config#getOfferColumns()}. The
 * columns the user chooses are kept for the user as those of a <code>&lt;table&gt;</code> are.
 * </p>
 *
 * <p>
 * The rows are the values of the reference of the object of the enclosing form model: of the
 * form's own object, or, inside an {@link ObjectFieldsElement <code>&lt;object-fields&gt;</code>},
 * of the referenced object, whose values are saved with the form as well. The parts of a
 * composition are edited in the rows and created by the Add button; the values of any other
 * reference are chosen by the Add button among the options of the reference and are not edited,
 * removing such a row unlinks the object (see {@link AttributeRowSetBinding}). An attribute that is
 * no reference cannot be shown.
 * </p>
 *
 * <p>
 * The same table is the field of a composition that has no view of its own, and the field of a
 * reference whose values are chosen in a table.
 * </p>
 *
 * <p>
 * Example configuration:
 * </p>
 *
 * <pre>
 * &lt;attribute-table attribute="items"&gt;
 *     &lt;columns&gt;
 *         &lt;column attribute="name"/&gt;
 *         &lt;column attribute="quantity"/&gt;
 *         &lt;column attribute="unitPrice" readonly="true"/&gt;
 *     &lt;/columns&gt;
 * &lt;/attribute-table&gt;
 * </pre>
 *
 * <p>
 * Like a field, the table follows the display mode of its attribute: its visibility, its create
 * visibility on a new object, a dynamic visibility, and the access rights of the user. A hidden
 * attribute hides the table, an attribute that may not be edited is displayed view only while the
 * form is edited. With {@link Config#getReadonly() <code>readonly="true"</code>}, the table only
 * displays its rows in any case. It shows what other fields and tables of the form change in them
 * before the form is saved.
 * </p>
 *
 * @see #forAttribute(String, boolean)
 * @see AttributeViewControl#showsTable(com.top_logic.model.TLStructuredTypePart,
 *      com.top_logic.basic.config.PolymorphicConfiguration)
 * @see ColumnDeclarations#offeredColumns(java.util.Collection, List)
 * @implNote The personalization of the table is stored under the identity
 *           {@link #tableIds(String, List)} derives.
 */
@InApp
public class AttributeTableElement implements UIElement {

	/**
	 * Configuration for {@link AttributeTableElement}.
	 */
	@TagName(Config.TAG_NAME)
	@TypeIcon("css:bi bi-table")
	public interface Config extends UIElement.Config, RowClassConfig, RowRoleConfig, RowAsConfig, OfferColumnsConfig {

		/** Tag name of the element in a view configuration. */
		String TAG_NAME = "attribute-table";

		@Override
		@ClassDefault(AttributeTableElement.class)
		Class<? extends UIElement> getImplementationClass();

		/** Configuration name for {@link #getAttribute()}. */
		String ATTRIBUTE = "attribute";

		/** Configuration name for {@link #getReadonly()}. */
		String READONLY = "readonly";

		/** Configuration name for {@link #getColumns()}. */
		String COLUMNS = "columns";

		/** Configuration name for {@link #getDetailDialog()}. */
		String DETAIL_DIALOG = "detail-dialog";

		/**
		 * The name of the reference attribute on the parent object.
		 */
		@Name(ATTRIBUTE)
		@Mandatory
		String getAttribute();

		/**
		 * @see #getAttribute()
		 */
		void setAttribute(String value);

		/**
		 * Whether the rows are only displayed, also while the form is edited.
		 *
		 * <p>
		 * The table then offers no command changing the rows, neither for the parts of a composition
		 * nor for the values of any other reference, and none of its cells is an input. The column
		 * selection, sorting and the detail dialog stay. A row added, removed or changed by another
		 * field or table of the form is shown at once.
		 * </p>
		 */
		@Name(READONLY)
		boolean getReadonly();

		/**
		 * @see #getReadonly()
		 */
		void setReadonly(boolean value);

		/**
		 * The column definitions for this table.
		 *
		 * <p>
		 * The attributes of the rows no column names are offered in the column selection, see
		 * {@link #getOfferColumns()}. Where the rows can be of more than one concrete type, the type
		 * of the row is offered as well; a column of the attribute <code>tType</code> shows it from
		 * the start. A column declared with <code>visible="false"</code> is offered as well, a
		 * column declared with <code>exists-if="false"</code> is neither displayed nor offered.
		 * </p>
		 */
		@Name(COLUMNS)
		@TreeProperty
		ColumnsConfig getColumns();

		/**
		 * Optional detail dialog configuration.
		 *
		 * <p>
		 * When set, each table row gets a "Detail" button that opens the configured dialog view with
		 * the row object injected into the specified channel.
		 * </p>
		 */
		@Name(DETAIL_DIALOG)
		@TreeProperty
		DetailDialogConfig getDetailDialog();
	}

	/**
	 * Configuration for the detail dialog opened from a row of an attribute table.
	 *
	 * <p>
	 * While the form of the table is edited, a form in the dialog edits the row as a part of that
	 * edit: the stored object of the row is locked for the dialog, and the changes are stored when the
	 * form of the table is saved.
	 * </p>
	 *
	 * @see com.top_logic.layout.view.form.OuterEdit
	 */
	@TagName("detail-dialog")
	public interface DetailDialogConfig extends ConfigurationItem {

		/**
		 * Path to the dialog view file, relative to {@code /WEB-INF/views/}.
		 */
		@Name("layout")
		@Mandatory
		@Format(ViewRefFormat.class)
		ViewRef getLayout();

		/**
		 * Dialog channel name to receive the row object.
		 */
		@Name("input-channel")
		@Mandatory
		String getInputChannel();

		/**
		 * Dialog channel name to receive the current edit mode state.
		 *
		 * <p>
		 * If not set, no edit-mode channel is injected into the dialog.
		 * </p>
		 */
		@Name("edit-mode-channel")
		String getEditModeChannel();

		/**
		 * Width of the dialog in pixels, {@code 0} for the {@link WindowElement.Config#getWidth()
		 * width} of the window in the dialog view.
		 *
		 * <p>
		 * A width the user gives the dialog by dragging its edges takes precedence.
		 * </p>
		 */
		@Name("width")
		int getWidth();

		/**
		 * Height of the dialog in pixels, {@code 0} for the {@link WindowElement.Config#getHeight()
		 * height} of the window in the dialog view: the height of its content, if the window has none.
		 *
		 * <p>
		 * A height the user gives the dialog by dragging its edges takes precedence.
		 * </p>
		 */
		@Name("height")
		int getHeight();
	}

	private final Config _config;

	/** The declared {@link Config#getColumns() columns}, in display order. */
	private final List<ColumnDeclaration> _columns;

	/** The names of the {@link #_columns declared columns}. */
	private final List<String> _declaredNames;

	/** The compiled {@link Config#getRowClass() row class function}. */
	private final RowFunction<String> _rowClass;

	/** The compiled {@link Config#getRowRole() row role function}. */
	private final RowFunction<ValueColor> _rowRole;

	/**
	 * Whether the table is the field of its attribute, see {@link #forField(String, String, boolean)}.
	 */
	private boolean _field;

	/**
	 * The title of the table {@link #_field as field}, {@code null} for the label of the attribute.
	 */
	private String _fieldTitle;

	/**
	 * Creates a new {@link AttributeTableElement} from configuration.
	 */
	@CalledByReflection
	public AttributeTableElement(InstantiationContext context, Config config) {
		_config = config;
		_columns = ColumnDeclarations.instantiate(context, config.getColumns());
		_declaredNames = ColumnDeclarations.declaredNames(_columns);
		_rowClass = RowFunction.rowClass(context, config);
		_rowRole = RowFunction.rowRole(context, config);
	}

	/**
	 * The table of the values of the given reference, as an <code>&lt;attribute-table&gt;</code>
	 * declaring nothing but the attribute shows it: in the main columns of the reference.
	 *
	 * @param attribute
	 *        The name of the reference on the object of the enclosing form model.
	 * @param readOnly
	 *        Whether the table only displays its rows, see {@link Config#getReadonly()}.
	 */
	public static AttributeTableElement forAttribute(String attribute, boolean readOnly) {
		Config config = TypedConfiguration.newConfigItem(Config.class);
		config.setAttribute(attribute);
		config.setReadonly(readOnly);
		return new AttributeTableElement(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, config);
	}

	/**
	 * The table of the values of the given reference as the field of the reference shows it: as
	 * {@link #forAttribute(String, boolean)}, titled in its own title bar - with the toolbar and the
	 * explanation of the attribute in it - also inside the view of the attribute, where the field
	 * stands.
	 *
	 * @param attribute
	 *        The name of the reference on the object of the enclosing form model.
	 * @param title
	 *        The title of the table, {@code null} for the label of the attribute.
	 * @param readOnly
	 *        Whether the table only displays its rows, see {@link Config#getReadonly()}.
	 */
	public static AttributeTableElement forField(String attribute, String title, boolean readOnly) {
		AttributeTableElement result = forAttribute(attribute, readOnly);
		result._field = true;
		result._fieldTitle = title;
		return result;
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		FormModel formModel = context.getFormModel();
		if (formModel == null) {
			throw new IllegalStateException(
				"AttributeTableElement must be nested inside a FormElement. No FormModel found in ViewContext.");
		}

		String attribute = _config.getAttribute();
		RowSetTableControl control = new RowSetTableControl(
			context, formModel, new AttributeRowSetBinding(attribute), _columns, RowEditPolicy.ALL);
		control.setFallbackTitle(attribute);
		if (_field) {
			control.setFieldTitle(_fieldTitle);
			control.setTitled(true);
		} else {
			// Where the place of use names the attribute, the table does not name it again.
			control.setTitled(!AttributeViewControl.isInsideAttributeView(context, formModel, attribute));
		}
		control.setOffersFurtherColumns(_config.getOfferColumns());
		control.setPersonalization(PersonalConfigViewStateStore.INSTANCE,
			tableIds(_config.getPersonalizationKey(), _declaredNames));
		control.setDetailDialog(_config.getDetailDialog());
		control.setReadOnly(_config.getReadonly());
		control.setCssClass(_config.getCssClass());
		control.setRowCssClass(_rowClass.bind(List.of()));
		control.setRowColor(_rowRole.bind(List.of()));
		control.init();
		return control;
	}

	/**
	 * The stable identities of the table of an attribute, under which the personalization of the
	 * table is stored, by the attribute holding the rows.
	 *
	 * <p>
	 * The identity is derived as that of a <code>&lt;table&gt;</code> (see
	 * {@link AbstractTableElement#tableId(String, java.util.Collection, boolean, java.util.Collection)}):
	 * the configured personalization key when there is one, else the structural signature, built
	 * from the qualified name of the attribute in place of the row types, and the declared columns.
	 * So the tables of two attributes keep their personalizations apart, while the tables of one
	 * attribute declaring the same columns - such as the table an attribute is shown in as its
	 * field, wherever it stands - share one.
	 * </p>
	 *
	 * @param personalizationKey
	 *        The configured personalization key, {@code null} or empty for none.
	 * @param declaredNames
	 *        The names of the declared columns, empty for a table showing the main columns.
	 * @return The identity of the table of the given attribute, {@code null} while it is not
	 *         resolved.
	 */
	public static Function<TLStructuredTypePart, TableId> tableIds(String personalizationKey,
			List<String> declaredNames) {
		return part -> part == null ? null
			: AbstractTableElement.tableId(personalizationKey, List.of(TLModelUtil.qualifiedName(part)), false,
				declaredNames);
	}
}
