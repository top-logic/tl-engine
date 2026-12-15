/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.top_logic.basic.util.ResKey;
import com.top_logic.model.ModelKind;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.annotate.TLModuleDisplayGroup;
import com.top_logic.model.resources.TLTypePartResourceProvider;
import com.top_logic.model.util.TLModelNamingConvention;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.model.visit.LabelVisitor;
import com.top_logic.ai.core.representation.AgentRepresentation;
import com.top_logic.ai.core.representation.AgentRepresentations;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.util.Resources;

/**
 * Generates a compact text digest of a {@link TLModel} for an agent run.
 *
 * <p>
 * The digest gives agents structural knowledge of the application model without requiring
 * exploration tool calls. It uses a notation chosen for token efficiency.
 * </p>
 *
 * <p>
 * Next to the structure it carries what the elements <em>mean</em>: the description (tooltip
 * resource) of a module, type, part or enum value, as a {@code //} comment - on the line after a
 * module header, on the line before a type, at the end of a part's or a value's line. An element
 * without a description gets no comment, and an enumeration none of whose values has one stays on
 * one line. The keys are the ones {@code listModules}, {@code listTypes}, {@code listTypeParts} and
 * {@code listClassifiers} read, so both answers agree, and the text is in the language of the
 * account the run acts for. Whitespace inside a description is collapsed, so every element stays on
 * one line. A description is never shortened: what an application states about an element - a unit,
 * a constraint - is often in its second sentence.
 * </p>
 *
 * <p>
 * Only <b>application</b> modules carry descriptions. A framework module keeps its structure-only
 * form even when it is asked for: on the demo application its descriptions made that call 3.6 times
 * as expensive in German (12.7k to 46k tokens), and {@code listTypes} still hands over the
 * description of the one framework type a run needs. A description of a readable type is as
 * readable as its name, so the scoping below covers the descriptions without a rule of its own.
 * </p>
 *
 * <p>
 * At its end, the digest names the emitted classes whose objects have an {@link AgentRepresentation},
 * so that the agent reads such an object with {@code getInstance} instead of collecting its linked
 * objects itself.
 * </p>
 *
 * <h2>A large model</h2>
 *
 * <p>
 * The digest fits the character budget of a tool result by its structure, not by a cut in the
 * middle: the module with the longest section keeps only the names of its types, then the next
 * longest, until the digest fits. A closing section names these modules and the call that delivers
 * them in full; a call that names modules gets only these, shortened the same way if they still do
 * not fit. See {@link #generate(TLModel, boolean, Collection, int, ModelSecurity, Locale)}.
 * </p>
 *
 * <h2>What the principal gets to see</h2>
 *
 * <p>
 * The digest is a <b>read surface</b>: it reaches the model in one piece and describes types the
 * principal may have no business knowing about. So it is scoped, and it is scoped the way the rest of
 * L2 is - against the rights of the run, not against a mode or a flag. {@link #generate(TLModel,
 * boolean, Collection, int, ModelSecurity, Locale)} is the only form; there is no argument-less one to forget, which
 * is the same shape {@code TidResolver.resolve} and {@code ExecutionResult.toJson} have carried since #289.
 * </p>
 *
 * <p>
 * The unit of the decision is the <b>type</b>, because that is what the digest describes and what
 * {@link ModelSecurity#accessibleTypes(com.top_logic.tool.boundsec.BoundCommandGroup)} answers about.
 * A class the principal may not read has no entry, not even a name in the shortened form of a
 * module, and a module whose classes are all inaccessible is
 * absent with its enumerations. What the digest never does is <em>describe</em> an inaccessible type.
 * </p>
 *
 * <p>
 * Three boundaries, stated so that an observation is not mistaken for a finding:
 * </p>
 *
 * <ul>
 * <li>An emitted type is written out in full - its generalizations and the target types of its parts
 * are <em>named</em> even where those types have no entry of their own. Naming is not describing, and
 * a definition with its references cut out would be a false statement about the type rather than a
 * narrower one. The same line the design draws for object labels, one level up.</li>
 * <li><b>Enumerations are not scoped</b>, because the engine's model access rights do not scope them:
 * a {@code <security-config>} grants on classes and on parts, and there is no grant an administrator
 * could write about an enumeration. They follow their module, which is scoped.</li>
 * <li>{@code accessibleTypes} resolves the principal's roles at the <b>global security root</b>. An
 * account that holds a role only on single objects - a scope rather than a tier - therefore does not
 * get that type advertised, although it may well read instances of it. The error is towards
 * disclosing less, and the instance surfaces are filtered per object anyway.</li>
 * </ul>
 *
 * @see ModelBrowserTool#outlineModel(Boolean, List, com.top_logic.ai.tool.api.ToolExecutionContext)
 * @see ModelSecurity#accessibleTypes(com.top_logic.tool.boundsec.BoundCommandGroup)
 */
public class ModelDigestGenerator {

	private static final Pattern WHITESPACE = Pattern.compile("\\s+");

	/**
	 * Generates a compact model digest of what the given principal may read, within the given
	 * character budget.
	 *
	 * <p>
	 * A digest that fits the budget is complete. Otherwise the module with the longest section is
	 * written with its type names only, without parts and descriptions, then the next longest, until
	 * the digest fits; a closing section names these modules and the call that delivers them in
	 * full. Every module and type name stays. If even the names of all modules exceed the budget,
	 * that form is returned anyway and the agent loop cuts it.
	 * </p>
	 *
	 * @param model
	 *        The application model to serialize.
	 * @param includeFramework
	 *        Whether to include framework/platform modules (tl.*, tl5.*) when no module names are
	 *        given.
	 * @param moduleNames
	 *        The names of the modules to describe, or {@code null} or empty for all application
	 *        modules (and the framework modules, if requested). A name selects its module whether it
	 *        is a framework module or not. A name that names no module the principal may read is
	 *        reported in a closing section - the same way whether the module does not exist or is
	 *        not readable, so the answer does not disclose a module the principal may not read.
	 * @param maxChars
	 *        The number of characters the digest may have, see
	 *        {@link com.top_logic.ai.tool.api.ToolExecutionContext#maxResultChars()}.
	 * @param security
	 *        The rights of the run's principal. Mandatory: what a read surface discloses is decided
	 *        against a principal, and a digest generated without one would have to name every type or
	 *        none.
	 * @param locale
	 *        The language the descriptions are written in - the UI language of the run's account.
	 * @return A text digest, or the empty string if the principal may read no type of any module the
	 *         request asked for and no requested name is to be reported.
	 */
	public static String generate(TLModel model, boolean includeFramework, Collection<String> moduleNames,
			int maxChars, ModelSecurity security, Locale locale) {
		if (security == null) {
			throw new IllegalStateException("A model digest is a read surface, and this call names no"
				+ " principal to scope it for. Pass the ModelSecurity of the agent run.");
		}
		Set<TLClass> accessible = security.accessibleTypes(SimpleBoundCommandGroup.READ);

		boolean selected = moduleNames != null && !moduleNames.isEmpty();
		Set<String> requested = selected ? new LinkedHashSet<>(moduleNames) : Set.of();
		List<TLModule> modules = model.getModules().stream()
			.filter(m -> selected ? requested.contains(m.getName()) : includeFramework || !isFrameworkModule(m))
			.sorted((a, b) -> a.getName().compareTo(b.getName()))
			.collect(Collectors.toList());

		Resources resources = Resources.getInstance(locale);
		List<ModuleSection> sections = new ArrayList<>();
		for (TLModule module : modules) {
			List<TLType> types = readableTypes(module, accessible);
			if (types == null) {
				continue;
			}
			// A framework module carries no descriptions, see the class comment.
			StringBuilder full = new StringBuilder();
			appendModule(full, module, types, isFrameworkModule(module) ? null : resources);
			StringBuilder names = new StringBuilder();
			appendModuleNames(names, module, types);
			sections.add(new ModuleSection(module.getName(), full.toString(), names.toString()));
		}

		List<String> notFound = new ArrayList<>(requested);
		for (ModuleSection section : sections) {
			notFound.remove(section.name());
		}
		String notFoundNote = notFoundNote(notFound);

		if (sections.isEmpty()) {
			// Nothing survived the scoping. An empty preamble would tell the model there is a model
			// and no types in it, which is a statement about the principal's rights rather than
			// about the application.
			return notFoundNote;
		}

		StringBuilder represented = new StringBuilder();
		appendRepresented(represented, modules, accessible);

		List<ModuleSection> bySize = new ArrayList<>(sections);
		bySize.sort(Comparator.comparingInt((ModuleSection section) -> section.full().length()).reversed());
		Set<String> shortened = new LinkedHashSet<>();
		String digest = assemble(sections, shortened, represented, notFoundNote);
		for (ModuleSection section : bySize) {
			if (digest.length() <= maxChars) {
				break;
			}
			shortened.add(section.name());
			digest = assemble(sections, shortened, represented, notFoundNote);
		}
		return digest;
	}

	/**
	 * The digest of the given sections, those named in {@code shortened} with their type names
	 * only.
	 */
	private static String assemble(List<ModuleSection> sections, Set<String> shortened,
			CharSequence represented, String notFoundNote) {
		StringBuilder sb = new StringBuilder();
		sb.append("# Application Model\n");
		sb.append(
			"// Notation: `name: Type` property · `name: -> Type` reference · `Type[]` collection · `(...)` modifiers: mandatory, derived, composite, override · `// text` description\n");
		sb.append(
			"// Type names: unqualified within the same module, else fully qualified. interface = abstract (no direct instances), class = instantiable.\n");
		for (ModuleSection section : sections) {
			sb.append(shortened.contains(section.name()) ? section.names() : section.full());
		}
		sb.append(represented);
		appendShortened(sb, sections, shortened);
		sb.append(notFoundNote);
		return sb.toString();
	}

	/**
	 * Appends the section naming the modules written with their type names only, and the call that
	 * delivers them in full, or nothing if no module was shortened.
	 */
	private static void appendShortened(StringBuilder sb, List<ModuleSection> sections, Set<String> shortened) {
		if (shortened.isEmpty()) {
			return;
		}
		// In the order of the digest, not in the order of shortening.
		List<String> names = sections.stream()
			.map(ModuleSection::name)
			.filter(shortened::contains)
			.collect(Collectors.toList());
		sb.append("\n## Shortened modules\n");
		sb.append("// To fit the size limit of a tool result, these modules list only the names of their types,"
			+ " without parts and descriptions. For their parts and descriptions call "
			+ ModelBrowserTool.OUTLINE_MODEL + " with " + ModelBrowserTool.MODULES + "=[...] naming a few of them"
			+ " at a time, e.g. " + ModelBrowserTool.MODULES + "=[\"" + names.get(0) + "\"].\n");
		sb.append(String.join(", ", names)).append("\n");
	}

	/**
	 * The section naming the requested module names that select no readable module, or the empty
	 * string if there is none.
	 *
	 * <p>
	 * A module that does not exist and a module the principal may read no class of are reported
	 * alike, so the answer does not disclose the existence of the latter.
	 * </p>
	 */
	private static String notFoundNote(List<String> notFound) {
		if (notFound.isEmpty()) {
			return "";
		}
		return "\n## Modules not found\n// No module you may read has one of these names: "
			+ String.join(", ", notFound) + "\n";
	}

	/**
	 * The full section of a module and the section that names only its types.
	 */
	private record ModuleSection(String name, String full, String names) {
		// Pure data.
	}

	/**
	 * Appends the classes of the given modules the principal may read whose objects have an
	 * {@link AgentRepresentation}, or nothing if there is none.
	 */
	private static void appendRepresented(StringBuilder sb, List<TLModule> modules, Set<TLClass> accessible) {
		List<String> represented = modules.stream()
			.flatMap(module -> module.getTypes().stream())
			.filter(type -> type instanceof TLClass tlClass && accessible.contains(tlClass)
				&& AgentRepresentations.hasRepresentation(tlClass))
			.map(TLModelUtil::qualifiedName)
			.sorted()
			.collect(Collectors.toList());
		if (represented.isEmpty()) {
			return;
		}
		sb.append("\n## Agent representations\n");
		sb.append("// getInstance describes an object of these types by a prepared representation, usually with"
			+ " its linked objects and their ids - read it instead of collecting them with query or"
			+ " further getInstance calls.\n");
		sb.append(String.join(", ", represented)).append("\n");
	}

	/**
	 * The types of the given module the digest describes, or {@code null} when the principal may read
	 * none of its classes.
	 *
	 * <p>
	 * A module with no readable class is omitted with its enumerations: an enumeration is not scoped
	 * by the engine's rights, so the module it belongs to is the only statement about it that can be
	 * made, and a module the principal reads nothing of is not one it should be told about.
	 * </p>
	 */
	private static List<TLType> readableTypes(TLModule module, Set<TLClass> accessible) {
		List<TLType> types = module.getTypes().stream()
			.filter(t -> t.getModelKind() != ModelKind.ASSOCIATION
				&& t.getModelKind() != ModelKind.DATATYPE)
			.filter(t -> !(t instanceof TLClass tlClass) || accessible.contains(tlClass))
			.sorted((a, b) -> a.getName().compareTo(b.getName()))
			.collect(Collectors.toList());

		if (types.stream().noneMatch(t -> t instanceof TLClass)) {
			return null;
		}
		return types;
	}

	/**
	 * Appends the given module with the given {@link #readableTypes(TLModule, Set) readable types},
	 * their parts and descriptions.
	 *
	 * @param resources
	 *        Where the descriptions come from, or {@code null} for a module that carries none.
	 */
	private static void appendModule(StringBuilder sb, TLModule module, List<TLType> types,
			Resources resources) {
		appendModuleHeader(sb, module, types, "");
		appendDescription(sb, resources, LabelVisitor.getModuleResourceKey(module));

		// Enums first (compact one-liners), then interfaces, then classes
		for (TLType type : types) {
			if (type instanceof TLEnumeration) {
				appendEnum(sb, (TLEnumeration) type, resources);
			}
		}
		for (TLType type : types) {
			if (type instanceof TLClass tlClass && isInterface(tlClass)) {
				appendStructuredType(sb, tlClass, "interface", resources);
			}
		}
		for (TLType type : types) {
			if (type instanceof TLClass tlClass && !isInterface(tlClass)) {
				appendStructuredType(sb, tlClass, "class", resources);
			}
		}
	}

	/**
	 * Appends the given module with the names of the given
	 * {@link #readableTypes(TLModule, Set) readable types} only, one line per kind.
	 */
	private static void appendModuleNames(StringBuilder sb, TLModule module, List<TLType> types) {
		appendModuleHeader(sb, module, types, " - type names only");
		appendNames(sb, "enum", types.stream().filter(t -> t instanceof TLEnumeration));
		appendNames(sb, "interface",
			types.stream().filter(t -> t instanceof TLClass tlClass && isInterface(tlClass)));
		appendNames(sb, "class",
			types.stream().filter(t -> t instanceof TLClass tlClass && !isInterface(tlClass)));
	}

	private static void appendNames(StringBuilder sb, String keyword, Stream<TLType> types) {
		List<String> names = types.map(TLType::getName).collect(Collectors.toList());
		if (names.isEmpty()) {
			return;
		}
		sb.append(keyword).append(" ").append(String.join(", ", names)).append("\n");
	}

	private static void appendModuleHeader(StringBuilder sb, TLModule module, List<TLType> types, String suffix) {
		// In TopLogic, ModelKind.CLASS covers both abstract/interface-like classes and concrete
		// classes. There is no ModelKind.INTERFACE — use isAbstract() to distinguish them.
		long classCount = types.stream()
			.filter(t -> t.getModelKind() == ModelKind.CLASS)
			.count();
		long enumCount = types.stream()
			.filter(t -> t instanceof TLEnumeration)
			.count();

		sb.append("\n## ").append(module.getName()).append(" (");
		sb.append(classCount).append(classCount == 1 ? " type" : " types");
		if (enumCount > 0) {
			sb.append(", ").append(enumCount).append(enumCount == 1 ? " enum" : " enums");
		}
		sb.append(")").append(suffix).append("\n");
	}

	private static void appendEnum(StringBuilder sb, TLEnumeration enumeration, Resources resources) {
		sb.append("\n");
		appendDescription(sb, resources, TLModelNamingConvention.getTypeLabelKey(enumeration));
		sb.append("enum ").append(enumeration.getName());
		List<? extends TLClassifier> classifiers = enumeration.getClassifiers();
		List<String> descriptions = classifiers.stream()
			.map(c -> description(resources, TLModelNamingConvention.resourceKey(c)))
			.collect(Collectors.toList());
		if (descriptions.stream().allMatch(d -> d == null)) {
			sb.append(" { ");
			for (int i = 0; i < classifiers.size(); i++) {
				if (i > 0) sb.append(", ");
				sb.append(classifiers.get(i).getName());
			}
			sb.append(" }\n");
			return;
		}
		sb.append(" {\n");
		for (int i = 0; i < classifiers.size(); i++) {
			sb.append("  ").append(classifiers.get(i).getName());
			if (descriptions.get(i) != null) {
				sb.append(" // ").append(descriptions.get(i));
			}
			sb.append("\n");
		}
		sb.append("}\n");
	}

	private static void appendStructuredType(StringBuilder sb, TLClass tlClass, String keyword,
			Resources resources) {
		sb.append("\n");
		appendDescription(sb, resources, TLModelNamingConvention.getTypeLabelKey(tlClass));
		sb.append(keyword).append(" ").append(tlClass.getName());

		// Generalizations
		List<TLClass> generalizations = tlClass.getGeneralizations();
		if (!generalizations.isEmpty()) {
			sb.append(" extends ");
			for (int i = 0; i < generalizations.size(); i++) {
				if (i > 0) sb.append(", ");
				sb.append(shortenTypeName(tlClass, generalizations.get(i)));
			}
		}

		List<? extends TLStructuredTypePart> localParts = tlClass.getLocalParts().stream()
			.sorted((a, b) -> a.getName().compareTo(b.getName()))
			.collect(Collectors.toList());

		if (localParts.isEmpty()) {
			sb.append(" { }\n");
			return;
		}

		sb.append(" {\n");
		for (TLStructuredTypePart part : localParts) {
			appendPart(sb, part, tlClass, resources);
		}
		sb.append("}\n");
	}

	private static void appendPart(StringBuilder sb, TLStructuredTypePart part, TLClass owner,
			Resources resources) {
		sb.append("  ").append(part.getName()).append(": ");

		// Arrow prefix for references
		boolean isReference = part.getModelKind() == ModelKind.REFERENCE;
		if (isReference) {
			sb.append("-> ");
		}

		// Type name (shortened if same module)
		TLType partType = part.getType();
		if (partType != null) {
			sb.append(shortenTypeName(owner, partType));
		} else {
			sb.append("?");
		}

		// Collection marker
		if (part.isMultiple()) {
			sb.append("[]");
		}

		// Modifiers
		List<String> modifiers = new ArrayList<>();
		if (part.isMandatory()) modifiers.add("mandatory");
		if (part.isDerived()) modifiers.add("derived");
		if (part.isOverride()) modifiers.add("override");
		if (isReference && isComposite(part)) modifiers.add("composite");

		if (!modifiers.isEmpty()) {
			sb.append(" (").append(String.join(", ", modifiers)).append(")");
		}

		String description = description(resources, TLTypePartResourceProvider.labelKey(part));
		if (description != null) {
			sb.append(" // ").append(description);
		}
		sb.append("\n");
	}

	/**
	 * Appends the description of the element with the given label key as a comment line, or nothing
	 * when it has none.
	 */
	private static void appendDescription(StringBuilder sb, Resources resources, ResKey labelKey) {
		String description = description(resources, labelKey);
		if (description != null) {
			sb.append("// ").append(description).append("\n");
		}
	}

	/**
	 * The tooltip of the given label key on one line, or {@code null} when the element has none or
	 * the module it belongs to is given no {@link Resources} because it carries no descriptions.
	 */
	private static String description(Resources resources, ResKey labelKey) {
		if (resources == null) {
			return null;
		}
		String tooltip = resources.getString(labelKey.tooltip(), null);
		if (tooltip == null) {
			return null;
		}
		String oneLine = WHITESPACE.matcher(tooltip).replaceAll(" ").trim();
		return oneLine.isEmpty() ? null : oneLine;
	}

	/**
	 * Shortens a type's qualified name if it's in the same module as the owning type.
	 */
	private static String shortenTypeName(TLType owner, TLType referenced) {
		if (referenced.getModule() != null && owner.getModule() != null
				&& referenced.getModule().equals(owner.getModule())) {
			return referenced.getName();
		}
		return TLModelUtil.qualifiedName(referenced);
	}

	/**
	 * Checks if a {@link TLClass} represents an interface in the sense of having no concrete
	 * instances.
	 *
	 * <p>
	 * In TopLogic, there is no dedicated {@code ModelKind.INTERFACE} — both abstract mixin types
	 * (declared as {@code <interface>} in model XML) and user-defined abstract classes return
	 * {@code ModelKind.CLASS}. The {@link TLClass#isAbstract()} flag is the closest available
	 * distinction and covers all non-instantiable types.
	 * </p>
	 */
	private static boolean isInterface(TLClass tlClass) {
		return tlClass.isAbstract();
	}

	private static boolean isComposite(TLStructuredTypePart part) {
		if (part instanceof TLReference ref) {
			return ref.getEnd().isComposite();
		}
		return false;
	}

	private static boolean isFrameworkModule(TLModule module) {
		TLModuleDisplayGroup displayGroup = module.getAnnotation(TLModuleDisplayGroup.class);
		if (displayGroup != null) {
			String groupValue = displayGroup.getValue();
			if (groupValue != null && groupValue.startsWith("tl")) {
				return true;
			}
		}
		String name = module.getName();
		return name.startsWith("tl.") || name.startsWith("tl5.");
	}
}
