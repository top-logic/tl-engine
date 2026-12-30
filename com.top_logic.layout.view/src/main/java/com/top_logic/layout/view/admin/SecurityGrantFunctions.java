/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.admin;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.basic.xml.TagUtil;
import com.top_logic.element.boundsec.manager.coverage.OperationUse;
import com.top_logic.element.boundsec.manager.coverage.SecurityCoverageCheck;
import com.top_logic.element.boundsec.manager.coverage.SecurityDefinitionEditor;
import com.top_logic.element.boundsec.manager.coverage.TypeGrants;
import com.top_logic.element.boundsec.manager.coverage.TypeGrants.Cell;
import com.top_logic.element.boundsec.manager.coverage.TypeGrants.Row;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.view.channel.InputValues;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.ui.ValueColor;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.security.AccessParentFunction;
import com.top_logic.model.security.AnyOfRelation;
import com.top_logic.model.security.ApplicableOperations;
import com.top_logic.model.security.DiscoverRight;
import com.top_logic.model.security.ModelAccessRights;
import com.top_logic.model.security.OperationRestriction;
import com.top_logic.model.security.RefererRelation;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * The functions of the page <code>admin/access-control/grants.view.xml</code>, which presents and
 * edits the grants on a type: which role holds which operation on the objects of the type and on
 * their attributes.
 *
 * <p>
 * The grants of a type are computed once by {@link #of(InputValues)} into the channel
 * {@link #GRANTS}, from which the other functions read them, so that the table showing them as a
 * matrix - a row per role, a column per operation - asks one analysis for all of its cells. A
 * changed grant is stored in the application configuration and takes effect when the stored access
 * definition is applied, see {@link TypeGrants}.
 * </p>
 *
 * @implNote The properties of the page reference the public methods (<code>class#method</code>).
 *           They write the access definition of the application without checking the rights of the
 *           current user: every view referencing them demands the operation
 *           <code>Administration</code> itself, by its <code>access-control</code>.
 */
public class SecurityGrantFunctions {

	/** Name of the input holding the type whose grants are edited, a {@link TLClass}. */
	public static final String SELECTED_TYPE = "selectedType";

	/** Name of the input holding the {@link TypeGrants} computed by {@link #of(InputValues)}. */
	public static final String GRANTS = "grants";

	/**
	 * Name of the color role of a cell whose state is stored but not yet in effect, and of a row
	 * whose grants never take effect: {@link ValueColor#WARNING}.
	 */
	public static final String PENDING_ROLE = ValueColor.WARNING.getExternalName();

	/** Separator between the places listed in a tooltip. */
	private static final String SEPARATOR = ", ";

	/** Separator between the paragraphs of a tooltip. */
	private static final String PARAGRAPH = "\n";

	/** The number of places listed in the tooltip of an operation before the list is cut. */
	private static final int MAX_LISTED_USES = 20;

	/** Starts the paragraph of {@link #info(InputValues)}. */
	private static final String HTML_PARAGRAPH_START = "<p>";

	/** Ends the paragraph of {@link #info(InputValues)}. */
	private static final String HTML_PARAGRAPH_END = "</p>";

	/** Marks a list of places that was cut. */
	private static final String MORE = "…";

	/**
	 * The grants on the given type, as an editor of them presents them.
	 *
	 * <p>
	 * They are computed from the access definition in effect and the changes stored but not yet
	 * applied. Compute them again to see a change made elsewhere.
	 * </p>
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #SELECTED_TYPE} is read.
	 * @return The grants, <code>null</code> for no type.
	 */
	public static TypeGrants of(InputValues inputs) {
		TLClass type = (TLClass) inputs.get(SELECTED_TYPE);
		if (type == null) {
			return null;
		}
		return new TypeGrants(SecurityCoverageCheck.getInstance().newAnalysis(), ModelAccessRights.getInstance(),
			new SecurityDefinitionEditor(), type);
	}

	/**
	 * Why the given type has no grants of its own, or none for some operations, as a paragraph of
	 * HTML.
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #GRANTS} is read.
	 * @return The explanation in the language of the user, <code>null</code> for a type deciding
	 *         all operations by grants of its own.
	 *
	 * @see #hasOwn(InputValues)
	 */
	public static String info(InputValues inputs) {
		TypeGrants grants = grants(inputs);
		if (grants == null) {
			return null;
		}
		ResKey explanation;
		AccessParentFunction parent = grants.getAccessParent();
		if (parent != null) {
			explanation = delegation(parent);
		} else if (grants.isExempt()) {
			explanation = I18NConstants.GRANTS_EXEMPT;
		} else {
			return null;
		}
		return HTML_PARAGRAPH_START + TagUtil.encodeXML(Resources.getInstance().getString(explanation))
			+ HTML_PARAGRAPH_END;
	}

	/**
	 * Whether the given type has grants of its own, for all operations or for the operations its
	 * access parent does not decide.
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #GRANTS} is read.
	 * @return Whether there are {@link #operations(InputValues) operations} to grant on the type,
	 *         <code>false</code> for no grants.
	 */
	public static boolean hasOwn(InputValues inputs) {
		TypeGrants grants = grants(inputs);
		return grants != null && !grants.getOperations().isEmpty();
	}

	/**
	 * What the given access parent decides, for the explanation of the grants of the type
	 * delegating to it.
	 *
	 * <p>
	 * An {@link AnyOfRelation} is told as several access parents, its label naming the candidates
	 * with the operations each of them is restricted to. An access parent not restricted to some
	 * operations that does not {@link AccessParentFunction#delegatesCreation() decide Create}, like
	 * a {@link RefererRelation}, is told as several access parents leaving Create to the type. An
	 * access parent {@link AccessParentFunction#includesSelf() including} the object itself is told
	 * as the type deciding together with its access parents.
	 * </p>
	 */
	static ResKey delegation(AccessParentFunction parent) {
		if (parent.includesSelf()) {
			return I18NConstants.GRANTS_DELEGATED_WITH_SELF__CANDIDATES.fill(parent.getLabel());
		}
		Set<BoundCommandGroup> operations = parent.getOperations();
		if (operations == null && !parent.delegatesCreation()) {
			return I18NConstants.GRANTS_DELEGATED_ANY_OF_OWN_CREATE__CANDIDATES.fill(parent.getLabel());
		}
		if (parent instanceof AnyOfRelation) {
			if (operations == null) {
				return I18NConstants.GRANTS_DELEGATED_ANY_OF__CANDIDATES.fill(parent.getLabel());
			}
			return (delegatesDiscover(parent) ? I18NConstants.GRANTS_DELEGATED_RESTRICTED_ANY_OF__CANDIDATES_OPERATIONS
				: I18NConstants.GRANTS_DELEGATED_RESTRICTED_ANY_OF_DISCOVER_IMPLIED__CANDIDATES_OPERATIONS)
					.fill(parent.getLabel(), operationLabels(operations));
		}
		if (operations == null) {
			return I18NConstants.GRANTS_DELEGATED__PARENT.fill(parent.getLabel());
		}
		return (delegatesDiscover(parent) ? I18NConstants.GRANTS_DELEGATED_RESTRICTED__PARENT_OPERATIONS
			: I18NConstants.GRANTS_DELEGATED_RESTRICTED_DISCOVER_IMPLIED__PARENT_OPERATIONS)
				.fill(parent.getRelation().getLabel(), operationLabels(operations));
	}

	/**
	 * Whether the given access parent decides Discover as an operation of its own, rather than
	 * leaving it to the operations it delegates (<code>discover="implied"</code>, see
	 * {@link OperationRestriction#getDiscover()}).
	 */
	static boolean delegatesDiscover(AccessParentFunction parent) {
		return parent.delegates(SimpleBoundCommandGroup.DISCOVER);
	}

	/**
	 * The labels of the given operations in the language of the user, ordered by the names of the
	 * operations, as a text listing them.
	 */
	static String operationLabels(Collection<BoundCommandGroup> operations) {
		Resources resources = Resources.getInstance();
		return operations.stream()
			.sorted(Comparator.comparing(BoundCommandGroup::getID))
			.map(operation -> resources.getString(labelKey(operation)))
			.collect(Collectors.joining(SEPARATOR));
	}

	/**
	 * The rows of the grants: one per role a user can hold on the objects of the type, followed by
	 * one per such role on each attribute.
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #GRANTS} is read.
	 * @return The rows, empty for no grants or a type without grants of its own.
	 */
	public static List<Row> rows(InputValues inputs) {
		TypeGrants grants = grants(inputs);
		return grants == null ? List.of() : grants.getRows();
	}

	/**
	 * The operations applying to the type: the built-in operations first, the declared ones after
	 * them.
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #GRANTS} is read.
	 * @return The operations, empty for no grants or a type without grants of its own.
	 */
	public static List<BoundCommandGroup> operations(InputValues inputs) {
		TypeGrants grants = grants(inputs);
		return grants == null ? List.of() : grants.getOperations();
	}

	/**
	 * The name of the given operation, which stays the same across sessions.
	 *
	 * @param inputs
	 *        The inputs of the page, which are not used.
	 * @param operation
	 *        An operation, see {@link #operations(InputValues)}.
	 * @return The name of the command group of the operation.
	 */
	public static String operationName(InputValues inputs, Object operation) {
		return ((BoundCommandGroup) operation).getID();
	}

	/**
	 * The label of the given operation, with what the operation allows as its tooltip.
	 *
	 * <p>
	 * The tooltip of an operation applying to the objects of the type is the description of the
	 * operation followed by the places of the application checking it on the type or on one of its
	 * generalizations. A place not declaring the type it checks is listed for an operation an
	 * application declares only; a built-in operation is checked by too many such places to tell
	 * something about the type.
	 * </p>
	 *
	 * <p>
	 * The tooltip of an operation {@link TypeGrants#isSingletonOperation(BoundCommandGroup) declared
	 * for a module singleton} of the type only, e.g. for the security root, is the description of
	 * the operation: what a role granted it may do.
	 * </p>
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #GRANTS} is read.
	 * @param column
	 *        The operation the column stands for, see {@link #operations(InputValues)}.
	 * @return An internationalized label in all supported languages.
	 */
	public static ResKey operationLabel(InputValues inputs, Object column) {
		TypeGrants grants = grants(inputs);
		BoundCommandGroup operation = (BoundCommandGroup) column;
		boolean singletonOperation = grants.isSingletonOperation(operation);
		List<OperationUse> uses = grants.getUses(operation);
		List<String> declared = new ArrayList<>();
		List<String> undeclared = new ArrayList<>();
		for (OperationUse use : uses) {
			switch (use.target()) {
				case TYPE -> declared.add(use.user());
				case ROOT -> {
					// Checked on the security root, which the description of the operation tells.
				}
				case UNKNOWN -> {
					if (!ApplicableOperations.isBuiltIn(operation)) {
						undeclared.add(use.user());
					}
				}
			}
		}
		boolean unchecked = uses.stream().allMatch(
			use -> use.target() == OperationUse.Target.UNKNOWN && ApplicableOperations.isBuiltIn(operation));
		ResKey.Builder builder = ResKey.builder();
		ResKey.Builder tooltip = builder.suffix(ResKey.TOOLTIP);
		for (Locale locale : ResourcesModule.getInstance().getSupportedLocales()) {
			Resources resources = Resources.getInstance(locale);
			builder.add(locale, resources.getString(labelKey(operation)));
			tooltip.add(locale, singletonOperation ? description(resources, operation)
				: operationTooltip(resources, operation, declared, undeclared, unchecked));
		}
		return builder.build();
	}

	/**
	 * The description of the given operation, empty for an operation without one.
	 */
	private static String description(Resources resources, BoundCommandGroup operation) {
		String description = resources.getString(labelKey(operation).tooltipOptional());
		return description == null ? "" : description;
	}

	private static String operationTooltip(Resources resources, BoundCommandGroup operation, List<String> declared,
			List<String> undeclared, boolean unchecked) {
		List<String> paragraphs = new ArrayList<>();
		String description = description(resources, operation);
		if (!description.isEmpty()) {
			paragraphs.add(description);
		}
		if (unchecked) {
			paragraphs.add(resources.getString(I18NConstants.GRANTS_NOT_CHECKED));
		}
		if (!declared.isEmpty()) {
			paragraphs.add(resources.getString(I18NConstants.GRANTS_CHECKED_BY__USERS.fill(list(declared))));
		}
		if (!undeclared.isEmpty()) {
			paragraphs.add(resources.getString(I18NConstants.GRANTS_UNDECLARED__USERS.fill(list(undeclared))));
		}
		return String.join(PARAGRAPH, paragraphs);
	}

	/**
	 * The key of the label of the given operation, the one of its command group.
	 */
	static ResKey labelKey(BoundCommandGroup operation) {
		return com.top_logic.tool.boundsec.simple.I18NConstants.COMMAND_GROUP_NAMES.key(operation.getID());
	}

	private static String list(List<String> users) {
		if (users.size() <= MAX_LISTED_USES) {
			return String.join(SEPARATOR, users);
		}
		return users.stream().limit(MAX_LISTED_USES).collect(Collectors.joining(SEPARATOR)) + SEPARATOR + MORE;
	}

	/**
	 * The role of the given row.
	 *
	 * @param inputs
	 *        The inputs of the page, which are not used.
	 * @param row
	 *        A row, see {@link #rows(InputValues)}.
	 * @return The role the row is about, <code>null</code> if the user must not discover it.
	 */
	public static BoundedRole role(InputValues inputs, Object row) {
		return (BoundedRole) DiscoverRight.filter(((Row) row).role());
	}

	/**
	 * What the grants of the given row are on: the attribute, the module singleton, or the type for
	 * a row about the objects of the type.
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #GRANTS} is read.
	 * @param row
	 *        A row, see {@link #rows(InputValues)}.
	 * @return The attribute or the singleton of the row, or the type for a row about the objects of
	 *         the type; <code>null</code> for a singleton the user must not discover.
	 */
	public static TLObject part(InputValues inputs, Object row) {
		Row grantRow = (Row) row;
		if (grantRow.singleton() != null) {
			return (TLObject) DiscoverRight.filter(grantRow.singleton());
		}
		return grantRow.attribute() != null ? grantRow.attribute() : grants(inputs).getType();
	}

	/**
	 * Whether the role of the given row holds the given operation, directly or through an implying
	 * operation, once the stored changes are applied.
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #GRANTS} is read.
	 * @param row
	 *        A row, see {@link #rows(InputValues)}.
	 * @param operation
	 *        An operation, see {@link #operations(InputValues)}.
	 * @return <code>null</code> where the operation cannot be granted, and for an attribute that is
	 *         not restricted.
	 */
	public static Boolean granted(InputValues inputs, Object row, Object operation) {
		Cell cell = cell(inputs, row, operation);
		if (!cell.applies() || !cell.restricted()) {
			return null;
		}
		return Boolean.valueOf(cell.granted());
	}

	/**
	 * Whether the grant of the given operation can be changed in the given row: the operation
	 * applies there, the role does not hold it through an implying operation, and the row is not
	 * about a module singleton, whose grants are shown as they are in effect.
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #GRANTS} is read.
	 * @param row
	 *        A row, see {@link #rows(InputValues)}.
	 * @param operation
	 *        An operation, see {@link #operations(InputValues)}.
	 * @return Whether a click on the cell changes the grant.
	 */
	public static boolean editable(InputValues inputs, Object row, Object operation) {
		try {
			return grants(inputs).isEditable((Row) row, (BoundCommandGroup) operation);
		} catch (ConfigurationException ex) {
			throw new TopLogicException(I18NConstants.ERROR_READING_ACCESS_DEFINITION__FILE
				.fill(new SecurityDefinitionEditor().getGrantsFile().getPath()), ex);
		}
	}

	/**
	 * Grants the given operation in the given row, or revokes it.
	 *
	 * <p>
	 * The change is stored in the application configuration and takes effect with "Apply
	 * configuration".
	 * </p>
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #GRANTS} is read.
	 * @param row
	 *        A row, see {@link #rows(InputValues)}.
	 * @param operation
	 *        An operation, see {@link #operations(InputValues)}.
	 * @param granted
	 *        Whether to grant the operation, no value revokes it.
	 * @return Always <code>null</code>.
	 */
	public static Object set(InputValues inputs, Object row, Object operation, Object granted) {
		try {
			grants(inputs).setGranted((Row) row, (BoundCommandGroup) operation, SearchExpression.isTrue(granted));
			return null;
		} catch (IOException ex) {
			throw new TopLogicException(I18NConstants.ERROR_WRITING_ACCESS_DEFINITION__FILE
				.fill(new SecurityDefinitionEditor().getGrantsFile().getPath()), ex);
		} catch (ConfigurationException ex) {
			throw new TopLogicException(I18NConstants.ERROR_READING_ACCESS_DEFINITION__FILE
				.fill(new SecurityDefinitionEditor().getGrantsFile().getPath()), ex);
		}
	}

	/**
	 * What a cell of the given grant tells beside its check mark: through which operation the role
	 * holds it - on the type, or on which attributes -, whether the shown state is still to be applied, whether the attribute is
	 * restricted at all.
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #GRANTS} is read.
	 * @param row
	 *        A row, see {@link #rows(InputValues)}.
	 * @param operation
	 *        An operation, see {@link #operations(InputValues)}.
	 * @param value
	 *        The value of the cell, which is not used.
	 * @return The tooltip in the language of the user, <code>null</code> for nothing to tell.
	 */
	public static String tooltip(InputValues inputs, Object row, Object operation, Object value) {
		Cell cell = cell(inputs, row, operation);
		if (!cell.applies()) {
			return null;
		}
		Resources resources = Resources.getInstance();
		List<String> parts = new ArrayList<>();
		if (!cell.impliedBy().isEmpty()) {
			String implying = cell.impliedBy().stream()
				.map(implied -> resources.getString(labelKey(implied)))
				.collect(Collectors.joining(SEPARATOR));
			parts.add(resources.getString(I18NConstants.GRANTS_IMPLIED__OPERATIONS.fill(implying)));
		}
		for (Map.Entry<BoundCommandGroup, List<TLStructuredTypePart>> entry : cell.impliedByAttributes().entrySet()) {
			String attributes = entry.getValue().stream()
				.map(MetaLabelProvider.INSTANCE::getLabel)
				.collect(Collectors.joining(SEPARATOR));
			parts.add(resources.getString(I18NConstants.GRANTS_IMPLIED_BY_ATTRIBUTES__OPERATION_ATTRIBUTES
				.fill(resources.getString(labelKey(entry.getKey())), attributes)));
		}
		if (cell.discoverReadable()) {
			parts.add(resources.getString(I18NConstants.GRANTS_DISCOVER_ATTRIBUTE));
		} else if (!cell.restricted()) {
			parts.add(resources.getString(I18NConstants.GRANTS_UNRESTRICTED));
		}
		if (cell.pending()) {
			parts.add(resources.getString(I18NConstants.GRANTS_PENDING));
		}
		return parts.isEmpty() ? null : String.join(PARAGRAPH, parts);
	}

	/**
	 * The color role marking a cell of the given grant: {@link ValueColor#WARNING warning} for a
	 * state that is stored but not yet in effect.
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #GRANTS} is read.
	 * @param row
	 *        A row, see {@link #rows(InputValues)}.
	 * @param operation
	 *        An operation, see {@link #operations(InputValues)}.
	 * @param value
	 *        The value of the cell, which is not used.
	 * @return The name of the role, <code>null</code> for a cell in effect as it is shown.
	 */
	public static String cellRole(InputValues inputs, Object row, Object operation, Object value) {
		return cell(inputs, row, operation).pending() ? PENDING_ROLE : null;
	}

	/**
	 * The color role marking the given row: {@link ValueColor#WARNING warning} for a role that
	 * cannot be held on the type, whose grants never take effect.
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #GRANTS} is read.
	 * @param row
	 *        A row, see {@link #rows(InputValues)}.
	 * @return The name of the role, <code>null</code> for a row of a role that can be held.
	 */
	public static String rowRole(InputValues inputs, Object row) {
		return grants(inputs).isIneffective((Row) row) ? PENDING_ROLE : null;
	}

	/**
	 * What the role cell of the given row tells: the {@link BoundedRole#getDescription()
	 * description} of the role, and, for a role that cannot be held on the type, that its grants
	 * never take effect and can only be revoked.
	 *
	 * @param inputs
	 *        The inputs of the page, of which {@link #GRANTS} is read.
	 * @param row
	 *        A row, see {@link #rows(InputValues)}.
	 * @param value
	 *        The value of the cell, which is not used.
	 * @return The tooltip in the language of the user, <code>null</code> for a role without a
	 *         description that can be held.
	 */
	public static String roleTooltip(InputValues inputs, Object row, Object value) {
		Row grantRow = (Row) row;
		List<String> parts = new ArrayList<>();
		String description = grantRow.role().getDescription();
		if (!description.isEmpty()) {
			parts.add(description);
		}
		if (grants(inputs).isIneffective(grantRow)) {
			parts.add(Resources.getInstance().getString(I18NConstants.GRANTS_INEFFECTIVE));
		}
		return parts.isEmpty() ? null : String.join(PARAGRAPH, parts);
	}

	/** The {@link #GRANTS} among the given inputs, <code>null</code> without a selected type. */
	private static TypeGrants grants(InputValues inputs) {
		return (TypeGrants) inputs.get(GRANTS);
	}

	private static Cell cell(InputValues inputs, Object row, Object operation) {
		try {
			return grants(inputs).getCell((Row) row, (BoundCommandGroup) operation);
		} catch (ConfigurationException ex) {
			throw new TopLogicException(I18NConstants.ERROR_READING_ACCESS_DEFINITION__FILE
				.fill(new SecurityDefinitionEditor().getGrantsFile().getPath()), ex);
		}
	}

}
