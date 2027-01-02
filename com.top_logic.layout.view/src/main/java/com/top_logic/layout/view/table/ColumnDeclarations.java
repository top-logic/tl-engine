/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.basic.Log;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.InputRef;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.DisplayAnnotations;
import com.top_logic.model.config.annotation.MainProperties;
import com.top_logic.model.util.TLModelI18N;
import com.top_logic.model.util.TLModelNamingConvention;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.table.Column;
import com.top_logic.table.GroupSpec;
import com.top_logic.table.SortColumn;
import com.top_logic.table.SortSpec;
import com.top_logic.tool.export.ExcelCellRenderer;

/**
 * What a list of {@link ColumnDeclaration}s amounts to: the columns it contributes, their names,
 * and the order they sort the table in.
 *
 * <p>
 * A table shows what it declares and offers the rest of what its rows hold, so that a user can put
 * any attribute of the row type on display without the table having to enumerate them all, and the
 * type of the rows where they can be of several, see {@link #offeredColumns(Collection, List)}. Both
 * halves are described the same way - by {@link ColumnDeclaration}s - and a column that is only
 * offered says so through its resolved {@link ColumnSetup#hiddenByDefault()}, wherever it comes
 * from.
 * </p>
 */
public class ColumnDeclarations {

	/**
	 * The name of the {@link #objectColumn(TLStructuredType) column showing the rows themselves}.
	 */
	public static final String OBJECT_COLUMN = "object";

	/**
	 * This class holds what a list of {@link ColumnDeclaration}s amounts to; it has no state of its
	 * own.
	 */
	private ColumnDeclarations() {
		// Static utilities only.
	}

	/**
	 * The instantiated declarations of a {@code <columns>} configuration, in declaration order.
	 *
	 * <p>
	 * A declaration that cannot be instantiated is reported and left out, and so is a column whose
	 * name another declaration already uses - a table refers to its columns by name, so two columns
	 * sharing one could not be told apart.
	 * </p>
	 *
	 * @param context
	 *        Instantiates the declarations and takes their problems.
	 * @param config
	 *        The declared columns, or {@code null} for a table declaring none.
	 */
	public static List<ColumnDeclaration> instantiate(InstantiationContext context, ColumnsConfig config) {
		if (config == null) {
			return List.of();
		}
		List<ColumnDeclaration> result = new ArrayList<>(config.getColumns().size());
		Set<String> names = new LinkedHashSet<>();
		for (PolymorphicConfiguration<? extends ColumnDeclaration> entry : config.getColumns()) {
			ColumnDeclaration declaration = context.getInstance(entry);
			if (declaration == null) {
				continue;
			}
			boolean unique = true;
			for (String name : declaration.declaredNames()) {
				if (!names.add(name)) {
					context.error("A table declares the column '" + name + "' more than once.");
					unique = false;
				}
			}
			if (unique) {
				result.add(declaration);
			}
		}
		return result;
	}

	/**
	 * The names of the columns the given declarations contribute, as far as they are known without
	 * rows, in declaration order.
	 */
	public static List<String> declaredNames(List<ColumnDeclaration> declarations) {
		List<String> result = new ArrayList<>();
		for (ColumnDeclaration declaration : declarations) {
			result.addAll(declaration.declaredNames());
		}
		return result;
	}

	/**
	 * The channels the functions of the given declarations read, see
	 * {@link ColumnDeclaration#inputs()}, each once, in declaration order.
	 */
	public static List<InputRef> inputs(List<ColumnDeclaration> declarations) {
		Map<ChannelRef, InputRef> result = new LinkedHashMap<>();
		for (ColumnDeclaration declaration : declarations) {
			for (InputRef input : declaration.inputs()) {
				result.putIfAbsent(input.getChannel(), input);
			}
		}
		return new ArrayList<>(result.values());
	}

	/**
	 * The order the given declarations sort the table in until the user sorts it themselves,
	 * {@link SortSpec#NONE} when none of them declares a direction.
	 */
	public static SortSpec defaultSort(List<ColumnDeclaration> declarations) {
		List<SortColumn> sortColumns = new ArrayList<>();
		for (ColumnDeclaration declaration : declarations) {
			sortColumns.addAll(declaration.defaultSort());
		}
		return sortColumns.isEmpty() ? SortSpec.NONE : new SortSpec(sortColumns);
	}

	/**
	 * The names of the columns the given declarations leave out in the compact display, see
	 * {@link ColumnDeclaration#hiddenWhenCompact()}.
	 *
	 * @see com.top_logic.layout.react.control.table.TableViewControl#setHiddenWhenCompact(Set)
	 */
	public static Set<String> hiddenWhenCompact(List<ColumnDeclaration> declarations) {
		Set<String> result = new LinkedHashSet<>();
		for (ColumnDeclaration declaration : declarations) {
			result.addAll(declaration.hiddenWhenCompact());
		}
		return result;
	}

	/**
	 * The columns the given declarations contribute, in display order.
	 */
	public static List<ColumnSetup> resolve(List<ColumnDeclaration> declarations, ColumnResolution scope) {
		List<ColumnSetup> result = new ArrayList<>();
		for (ColumnDeclaration declaration : declarations) {
			result.addAll(declaration.resolve(scope));
		}
		return result;
	}

	/**
	 * The names of the declared columns the current user is not offered: those the declarations
	 * announce (see {@link ColumnDeclaration#declaredNames()}) but did not resolve to a column,
	 * since the user's access rights withhold them: only security at attribute level does so, a
	 * read grant of the attribute itself listing no role the user holds; the read right on the type
	 * of the rows never does. A column resolved for the user but withheld for the time being is
	 * told by {@link ColumnExistence#withheldColumns()}.
	 *
	 * <p>
	 * A configuration referring to such a column (e.g. a declared filter) is no configuration
	 * error, in contrast to one referring to a column the table does not declare at all.
	 * </p>
	 *
	 * @param declaredNames
	 *        The names the declarations of the table announce.
	 * @param columns
	 *        The columns built for the current user.
	 */
	public static Set<String> withheld(Collection<String> declaredNames, List<? extends Column<?, ?>> columns) {
		Set<String> result = new LinkedHashSet<>(declaredNames);
		for (Column<?, ?> column : columns) {
			result.remove(column.name());
		}
		return result;
	}

	/**
	 * The part of a table's declared grouping that takes effect for the current user: the grouping
	 * columns that were built for the user, in the declared order.
	 *
	 * <p>
	 * A grouping column {@link #withheld(Collection, List) withheld} from the user is left out
	 * silently, so that the table is displayed as if it were not grouped by it. A grouping column
	 * the table does not declare at all is a configuration error: it is reported and left out as
	 * well, so that the table is still displayed.
	 * </p>
	 *
	 * @param log
	 *        Where a grouping column the table does not declare is reported.
	 * @param table
	 *        How the table is named in an error message, so that a developer finds the declaration.
	 * @param grouping
	 *        The declared grouping.
	 * @param declaredNames
	 *        The names the declarations of the table announce.
	 * @param columns
	 *        The columns built for the current user.
	 */
	public static GroupSpec grouping(Log log, String table, GroupSpec grouping, Collection<String> declaredNames,
			List<? extends Column<?, ?>> columns) {
		if (grouping.columns().isEmpty()) {
			return grouping;
		}
		Set<String> withheld = withheld(declaredNames, columns);
		Set<String> built = new LinkedHashSet<>();
		for (Column<?, ?> column : columns) {
			built.add(column.name());
		}
		List<String> result = new ArrayList<>(grouping.columns().size());
		for (String name : grouping.columns()) {
			if (built.contains(name)) {
				result.add(name);
			} else if (!withheld.contains(name)) {
				log.error("Table '" + table + "' is grouped by the column '" + name
					+ "', which it does not declare. Its columns are: " + built + ".");
			}
		}
		return result.size() == grouping.columns().size() ? grouping : new GroupSpec(result);
	}

	/**
	 * The names of the given columns that are displayed only once the user selects them, in the
	 * order they are offered in.
	 *
	 * <p>
	 * Whether a column starts out hidden is what its own setup says, so a column offered by a table
	 * and one offered from inside a declaration reach the display the same way.
	 * </p>
	 */
	public static Set<String> hiddenByDefault(List<ColumnSetup> setups) {
		Set<String> result = new LinkedHashSet<>();
		for (ColumnSetup setup : setups) {
			if (setup.hiddenByDefault()) {
				result.add(setup.name());
			}
		}
		return result;
	}

	/**
	 * The renderers writing the values of the given columns into an Excel export, by column name.
	 *
	 * <p>
	 * A column whose type brings no renderer of its own, and whose declaration configures none, has
	 * no entry: it is written by the default renderer.
	 * </p>
	 *
	 * @see ColumnSetup#exportRenderer()
	 */
	public static Map<String, ExcelCellRenderer> exportRenderers(List<ColumnSetup> setups) {
		Map<String, ExcelCellRenderer> result = new HashMap<>();
		for (ColumnSetup setup : setups) {
			ExcelCellRenderer renderer = setup.exportRenderer();
			if (renderer != null) {
				result.put(setup.name(), renderer);
			}
		}
		return result;
	}

	/**
	 * The columns to show for objects of the given type where nothing else says which: those the
	 * type names as its main properties, and all of its non-hidden attributes when it names none it
	 * holds.
	 *
	 * @param type
	 *        The type of the objects the columns show, or {@code null} when it is unknown - there
	 *        is then nothing to derive columns from.
	 */
	public static List<ColumnDeclaration> mainColumns(TLStructuredType type) {
		if (type == null) {
			return List.of();
		}
		List<ColumnDeclaration> result = new ArrayList<>();
		for (String name : DisplayAnnotations.getMainProperties(type)) {
			TLStructuredTypePart part = type.getPart(name);
			if (part != null) {
				result.add(AttributeColumn.derived(part));
			}
		}
		if (!result.isEmpty()) {
			return result;
		}
		for (TLStructuredTypePart part : type.getAllParts()) {
			if (DisplayAnnotations.isHidden(part)) {
				continue;
			}
			result.add(AttributeColumn.derived(part));
		}
		return result;
	}

	/**
	 * The columns to show for the values of the given reference where nothing else says which:
	 * those the reference names as its main properties, else the {@link #mainColumns(TLStructuredType)
	 * main columns of the type} of the values.
	 *
	 * <p>
	 * The main properties of a reference tell its values apart where it holds them - the members
	 * of a mailing list by name, department and e-mail address, say -, while other places keep
	 * showing the values with the main properties of their type.
	 * </p>
	 *
	 * @param reference
	 *        The reference holding the values, {@code null} for values no reference holds.
	 * @param type
	 *        The type of the values, or {@code null} when it is unknown - there is then nothing to
	 *        derive columns from.
	 */
	public static List<ColumnDeclaration> mainColumns(TLStructuredTypePart reference, TLStructuredType type) {
		if (reference == null || type == null) {
			return mainColumns(type);
		}
		MainProperties annotation = reference.getAnnotation(MainProperties.class);
		List<String> properties = annotation == null ? null : annotation.getProperties();
		if (properties == null) {
			return mainColumns(type);
		}
		List<ColumnDeclaration> result = new ArrayList<>();
		for (String name : properties) {
			TLStructuredTypePart part = type.getPart(name);
			if (part != null) {
				result.add(AttributeColumn.derived(part));
			}
		}
		return result.isEmpty() ? mainColumns(type) : result;
	}

	/**
	 * The columns a table declaring none displays for the values of the given reference: the
	 * {@link #mainColumns(TLStructuredTypePart, TLStructuredType) main columns} of the reference,
	 * and the {@link #objectColumn(TLStructuredType) object column} where there are none, so that
	 * the rows are visible in either case.
	 *
	 * @param reference
	 *        The reference holding the values, {@code null} for values no reference holds.
	 * @param type
	 *        The type of the values, or {@code null} when it is unknown - there is then nothing to
	 *        derive columns from.
	 */
	public static List<ColumnDeclaration> defaultColumns(TLStructuredTypePart reference, TLStructuredType type) {
		List<ColumnDeclaration> result = mainColumns(reference, type);
		return result.isEmpty() && type != null ? List.of(objectColumn(type)) : result;
	}

	/**
	 * The columns a table declaring none displays for rows of the given type: the
	 * {@link #mainColumns(TLStructuredType) main columns}, and the
	 * {@link #objectColumn(TLStructuredType) object column} for a type that has none, so that the
	 * rows are visible in either case.
	 *
	 * @param type
	 *        The type of the rows, or {@code null} when it is unknown - there is then nothing to
	 *        derive columns from.
	 */
	public static List<ColumnDeclaration> defaultColumns(TLStructuredType type) {
		return defaultColumns(null, type);
	}

	/**
	 * The column showing objects of the given type by their display labels, headed by the label of
	 * the type.
	 *
	 * <p>
	 * It is what a table shows whose rows hold nothing it could show in a column of its own - a
	 * table declaring no columns over objects of a type without attributes.
	 * </p>
	 *
	 * @param type
	 *        The type of the objects the column shows.
	 */
	public static ColumnDeclaration objectColumn(TLStructuredType type) {
		return ComputedColumn.rows(OBJECT_COLUMN, TLModelNamingConvention.getTypeLabelKey(type));
	}

	/**
	 * The columns to <em>offer</em> for objects of the given types in addition to the ones already
	 * covered: those of their attributes a form would display, too, and the type of the objects
	 * where they may be of more than one.
	 *
	 * <p>
	 * They start out hidden; what is shown is what someone chose to show, and the rest is a choice
	 * the user makes in the column selection.
	 * </p>
	 *
	 * <p>
	 * The type of an object is its attribute {@link TLObject#T_TYPE_ATTR}, which no form displays. As
	 * a column it tells the rows of several types apart, so it is offered where objects of more than
	 * one concrete type can be displayed, judged over all of the given types and their
	 * specializations. Where all objects are of the same type, it is not offered. A table declaring
	 * the attribute as a column, or a type naming it among its main properties, shows it in either
	 * case.
	 * </p>
	 *
	 * @param covered
	 *        The names of the columns already accounted for, which are not offered a second time.
	 * @param types
	 *        The types of the objects the columns show, empty when they are unknown - nothing is then
	 *        offered.
	 */
	public static List<ColumnDeclaration> offeredColumns(Collection<String> covered,
			List<? extends TLStructuredType> types) {
		Set<String> seen = new LinkedHashSet<>(covered);
		List<ColumnDeclaration> result = new ArrayList<>();
		for (TLStructuredType type : types) {
			for (TLStructuredTypePart part : type.getAllParts()) {
				if (DisplayAnnotations.isHidden(part) || !seen.add(part.getName())) {
					continue;
				}
				result.add(AttributeColumn.offered(part));
			}
		}
		if (!seen.contains(TLObject.T_TYPE_ATTR)) {
			TLStructuredTypePart typePart = typePart(types);
			if (typePart != null && isPolymorphic(types)) {
				result.add(AttributeColumn.offered(typePart));
			}
		}
		return result;
	}

	/**
	 * The attribute {@link TLObject#T_TYPE_ATTR} holding the type of an object, as the first of the
	 * given types having it defines it, or {@code null} when none does.
	 */
	public static TLStructuredTypePart typePart(Collection<? extends TLStructuredType> types) {
		for (TLStructuredType type : types) {
			TLStructuredTypePart part = type.getPart(TLObject.T_TYPE_ATTR);
			if (part != null) {
				return part;
			}
		}
		return null;
	}

	/**
	 * The label of a column showing the attribute of the given name for objects of the given types.
	 *
	 * <p>
	 * Where only one attribute of that name exists, it is the label of this attribute. Where the
	 * types hold different ones, the column shows the values of all of them, and its label is their
	 * {@link TLModelI18N#getCommonI18NKey(Collection) common label}. Where none of the types holds
	 * such an attribute, or the types are unknown, it is the name itself.
	 * </p>
	 *
	 * @param types
	 *        The types of the objects the column shows, in their order.
	 * @param attribute
	 *        The name of the attribute.
	 */
	public static ResKey attributeLabel(Collection<? extends TLStructuredType> types, String attribute) {
		Set<TLStructuredTypePart> parts = new LinkedHashSet<>();
		for (TLStructuredType type : types) {
			TLStructuredTypePart part = type.getPart(attribute);
			if (part != null) {
				parts.add(part);
			}
		}
		return switch (parts.size()) {
			case 0 -> ResKey.text(attribute);
			case 1 -> TLModelNamingConvention.getTypePartLabelKey(parts.iterator().next());
			default -> TLModelI18N.getCommonI18NKey(parts);
		};
	}

	/**
	 * Whether objects of the given types can be of more than one concrete type, the
	 * specializations of the given types included.
	 */
	private static boolean isPolymorphic(List<? extends TLStructuredType> types) {
		List<TLClass> classes = new ArrayList<>(types.size());
		for (TLStructuredType type : types) {
			if (type instanceof TLClass clazz) {
				classes.add(clazz);
			}
		}
		return TLModelUtil.getConcreteSubclasses(classes).size() > 1;
	}

}
