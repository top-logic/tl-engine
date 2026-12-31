/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.cache;

import static com.top_logic.basic.shared.collection.factory.CollectionFactoryShared.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import org.apache.commons.collections4.map.ListOrderedMap;

import com.google.common.collect.ImmutableSet;

import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.knowledge.searching.FullTextExtractor;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.TooltipProvider;
import com.top_logic.layout.provider.icon.IconProvider;
import com.top_logic.layout.provider.icon.ProxyIconProvider;
import com.top_logic.layout.provider.icon.StaticIconProvider;
import com.top_logic.mig.html.SimpleTooltipProvider;
import com.top_logic.model.ModelKind;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLClassPart;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLNamed;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.annotate.DisplayAnnotations;
import com.top_logic.model.annotate.InstancePresentation;
import com.top_logic.model.annotate.TLLifecycleHandler;
import com.top_logic.model.annotate.TLSortOrder;
import com.top_logic.model.annotate.persistency.LinkTables;
import com.top_logic.model.annotate.ui.TLDynamicColor;
import com.top_logic.model.annotate.ui.TLDynamicIcon;
import com.top_logic.model.annotate.ui.TLIDColumn;
import com.top_logic.model.annotate.ui.TLLabel;
import com.top_logic.model.annotate.ui.TLTooltip;
import com.top_logic.model.annotate.ui.ValueColorProvider;
import com.top_logic.model.annotate.util.TLAnnotations;
import com.top_logic.model.composite.CompositeStorage;
import com.top_logic.model.composite.ContainerStorage;
import com.top_logic.model.composite.LinkTable;
import com.top_logic.model.composite.SourceTable;
import com.top_logic.model.composite.TargetTable;
import com.top_logic.model.initializer.TLObjectInitializer;
import com.top_logic.model.provider.DefaultProvider;
import com.top_logic.model.util.TLModelUtil;

/**
 * Performs operations on a {@link TLModel} like calculating of subclasses of a given
 * {@link TLClass}.
 * <p>
 * This class computes the data every time anew. The subclass {@link TLModelCacheEntry} is used by
 * the {@link TLModelCacheService} to cache the data.
 * </p>
 * 
 * @author <a href="mailto:jst@top-logic.com">Jan Stolzenburg</a>
 */
public class TLModelOperations {

	/** The {@link TLModelOperations} instance. */
	public static final TLModelOperations INSTANCE = new TLModelOperations();

	/**
	 * Identifies the state of the model these operations answer for.
	 *
	 * <p>
	 * Whoever keeps something computed from the model remembers this object, and computes it again, when
	 * these operations return another one. Within a transaction that changes the model, the state is a
	 * different one than outside.
	 * </p>
	 *
	 * @return The same object, as long as the model does not change. Without a cache, changes of the model
	 *         are not observed, so that each call returns a new object.
	 */
	public Object getModelState() {
		return new Object();
	}

	/**
	 * The recursive super classes.
	 * <p>
	 * Includes the given {@link TLClass} itself.
	 * </p>
	 * <p>
	 * The result is depth-first sorted. Only the first occurrence of a {@link TLClass} in the super
	 * class graph is relevant.
	 * </p>
	 * 
	 * @return The {@link Set} can be unmodifiable, if it was returned from the cache.
	 */
	public Set<TLClass> getSuperClasses(TLClass tlClass) {
		return computeSuperClasses(tlClass);
	}

	/** Computes the data for {@link #getSuperClasses(TLClass)}. */
	protected LinkedHashSet<TLClass> computeSuperClasses(TLClass tlClass) {
		LinkedHashSet<TLClass> result = linkedSet();
		result.add(tlClass);
		for (TLClass superClass : tlClass.getGeneralizations()) {
			result.addAll(getSuperClasses(superClass));
		}
		return result;
	}

	/**
	 * The recursive subclasses.
	 * <p>
	 * Includes the given {@link TLClass} itself.
	 * </p>
	 * <p>
	 * The result is unsorted as subclasses have no order.
	 * </p>
	 * 
	 * @return The {@link Set} can be unmodifiable, if it was returned from the cache.
	 */
	public Set<TLClass> getSubClasses(TLClass tlClass) {
		return computeSubClasses(tlClass);
	}

	/** Computes the data for {@link #getSubClasses(TLClass)}. */
	protected Set<TLClass> computeSubClasses(TLClass tlClass) {
		Set<TLClass> result = set();
		result.add(tlClass);
		return addSpecializationsRecursively(result, tlClass);
	}

	private <T extends Set<TLClass>> T addSpecializationsRecursively(T result, TLClass tlClass) {
		for (TLClass subClass : tlClass.getSpecializations()) {
			result.addAll(getSubClasses(subClass));
		}
		return result;
	}

	/**
	 * The tables in which instances of the given {@link TLClass} can be stored.
	 * <p>
	 * This includes tables in which instances of subclasses are stored.
	 * </p>
	 * <p>
	 * The result is unsorted, as the tables are computed from the subclasses. And as subclasses
	 * have no order their tables too have no order.
	 * </p>
	 * 
	 * @return The {@link Map} can be unmodifiable, if it was returned from the cache.
	 */
	public Map<String, ? extends Set<TLClass>> getPotentialTables(TLClass tlClass) {
		return computePotentialTables(tlClass);
	}

	/** Computes the data for {@link #getPotentialTables(TLClass)}. */
	protected Map<String, Set<TLClass>> computePotentialTables(TLClass tlClass) {
		return TLModelUtil.potentialTablesUncached(tlClass, false);
	}

	/**
	 * The {@link TLStructuredTypePart} of the {@link TLClass} with the given
	 * {@link TLStructuredType#getName() name}.
	 * <p>
	 * Searches in the super classes, too, recursively.
	 * </p>
	 * 
	 * @return The requested part, or <code>null</code> if neither this type nor one of its super
	 *         classes has a part with that name.
	 */
	public TLStructuredTypePart getAttribute(TLClass tlClass, String name) {
		/* Don't use "getAllAttributes(TLClass)" here. This way the method returns early without
		 * having to collect every attribute first. */
		for (TLClass superClass : getSuperClasses(tlClass)) {
			for (TLStructuredTypePart attribute : superClass.getLocalParts()) {
				if (attribute.getName().equals(name)) {
					return attribute;
				}
			}
		}
		return null;
	}

	/**
	 * The {@link TLStructuredTypePart}s of the given {@link TLClass} and its super classes,
	 * recursively.
	 * 
	 * @return The {@link List} is ordered by the {@link TLSortOrder}. The {@link List} can be
	 *         unmodifiable, if it was returned from the cache.
	 */
	public List<? extends TLStructuredTypePart> getAllAttributes(TLClass tlClass) {
		if (tlClass.getModelKind() == ModelKind.CLASS) {
			return TLModelUtil.calcAllPartsUncached(tlClass);
		}
		return tlClass.getLocalClassParts();
	}

	/**
	 * Computes the data for {@link #getAllAttributes(TLClass)} and
	 * {@link #getAttribute(TLClass, String)}.
	 */
	protected ListOrderedMap<String, TLStructuredTypePart> computeAllAttributes(TLClass tlClass) {
		if (tlClass.getModelKind() == ModelKind.CLASS) {
			return toMap(TLModelUtil.calcAllPartsUncached(tlClass));
		}
		return toMap(tlClass.getLocalClassParts());
	}

	private ListOrderedMap<String, TLStructuredTypePart> toMap(Iterable<TLClassPart> metaAttributes) {
		ListOrderedMap<String, TLStructuredTypePart> map = new ListOrderedMap<>();
		for (TLStructuredTypePart attribute : metaAttributes) {
			map.put(attribute.getName(), attribute);
		}
		return map;
	}

	/**
	 * The {@link TLClassPart}s of subclasses.
	 * <p>
	 * Does not include the attributes from the {@link TLClass} itself.
	 * </p>
	 * <p>
	 * The result is unsorted, as subclasses have no order, and therefore their attributes have no
	 * order, too.
	 * </p>
	 * 
	 * @return The {@link Set} can be unmodifiable, if it was returned from the cache.
	 */
	public Set<TLClassPart> getAttributesOfSubClasses(TLClass tlClass) {
		return computeAttributesOfSubClasses(tlClass);
	}

	/** Computes the data for {@link #getAttributesOfSubClasses(TLClass)}. */
	protected Set<TLClassPart> computeAttributesOfSubClasses(TLClass tlClass) {
		Set<TLClassPart> result = set();
		Set<TLClass> subClasses = addSpecializationsRecursively(set(), tlClass);
		for (TLClass subClass : subClasses) {
			result.addAll(subClass.getLocalClassParts());
		}
		return result;
	}

	/**
	 * Computes the parts that override the given part, i.e. the {@link TLStructuredTypePart} that
	 * have the same {@link TLStructuredTypePart#getDefinition()} and whose owner is a
	 * specialisation of the owner of the given part.
	 */
	public Set<TLStructuredTypePart> getOverrides(TLStructuredTypePart part) {
		TLStructuredType owner = part.getOwner();
		if (owner.getModelKind() != ModelKind.CLASS) {
			return Collections.emptySet();
		}

		return computeOverrides((TLClass) owner, part);
	}

	/**
	 * Computes the result for {@link #getOverrides(TLStructuredTypePart)} in case the owner of the
	 * part is a {@link TLClass}.
	 */
	protected Set<TLStructuredTypePart> computeOverrides(TLClass owner, TLStructuredTypePart part) {
		String partName = part.getName();
		Set<TLStructuredTypePart> allParts = Collections.emptySet();

		Set<TLClass> specializations = getSubClasses(owner);
		for (TLClass specialization : specializations) {
			if (specialization == owner) {
				// part
				continue;
			}
			for (TLStructuredTypePart localPart : specialization.getLocalParts()) {
				if (localPart.getName().equals(partName)) {
					switch (allParts.size()) {
						case 0: {
							allParts = Collections.singleton(localPart);
							break;
						}
						case 1: {
							allParts = new HashSet<>(allParts);
							allParts.add(localPart);
							break;
						}
						default: {
							allParts.add(localPart);
							break;
						}
					}
					break;
				}
			}
		}
		return allParts;
	}

	/**
	 * The part of the given type that is used when the given part is accessed on an object of that
	 * type.
	 * 
	 * <p>
	 * This is the (potential) override of the accessed part in the given type. If the accessed part
	 * is defined in a subtype of the given type, the definition in the given type is returned. This
	 * allows to use the overriding part of a subtype to access a value of an object of the super
	 * type. This is allowed only for convenience. Being pedantic makes object access in some
	 * scenarios more complicated (e.g. copying values of common attributes of an object to an
	 * instance of a supertype).
	 * </p>
	 * 
	 * @param actualType
	 *        The concrete type of the accessed object, must not be <code>null</code>.
	 * @param accessedPart
	 *        A part of the given type, of a super type thereof, or of a subtype thereof that
	 *        overrides a part of the given type.
	 * @return The part of the given type to use for accessing the given part, or <code>null</code>,
	 *         if the given part does not belong to the given type (or did not exist in the revision
	 *         of the given type).
	 */
	public TLStructuredTypePart resolvePart(TLStructuredType actualType, TLStructuredTypePart accessedPart) {
		// The accessed type may be a historic type, look up the part in the revision of that type.
		TLStructuredTypePart partInTypeRev = WrapperHistoryUtils.getWrapper(actualType.tRevision(), accessedPart);
		if (partInTypeRev == null) {
			// Part does not exist at the time of the accessed type.
			return null;
		}
		if (actualType == partInTypeRev.getOwner()) {
			// Short-cut for the case where the matching/correct part override was given.
			return partInTypeRev;
		}

		// Check whether the given part has a definition in the actual type.
		TLStructuredTypePart definition = partInTypeRev.getDefinition();
		TLStructuredType definingType = definition.getOwner();
		if (definingType == null || !TLModelUtil.isGeneralization(definingType, actualType)) {
			// Part of an unrelated type.

			// Note: This still allows to use the overridden part of a subtype to access a value of
			// an object of the super type. This is allowed only for convenience. Being pedantic
			// makes object access in some scenarios more complicated (e.g. copying values of
			// common attributes of an object to an instance of a supertype).
			return null;
		}
		if (actualType == definingType) {
			// Short-cut for the case where an overriding part was used to access the defining
			// type.
			return definition;
		}

		// Lookup by name in the concrete type.
		return actualType.getPart(partInTypeRev.getName());
	}

	/**
	 * Describes how the given part is accessed on an object of the given type.
	 * 
	 * @param actualType
	 *        The concrete type of the accessed object, must not be <code>null</code>.
	 * @param accessedPart
	 *        See {@link #resolvePart(TLStructuredType, TLStructuredTypePart)}.
	 * @return The access to the given part, never <code>null</code>.
	 */
	public PartAccess getPartAccess(TLStructuredType actualType, TLStructuredTypePart accessedPart) {
		return new PartAccess(resolvePart(actualType, accessedPart), accessedPart.tValid());
	}

	/**
	 * The global {@link TLClass}es in the given {@link TLModel}.
	 * <p>
	 * "Global" means, it is either defined directly in the scope of a {@link TLModule} or
	 * {@link TLModule#getSingletons() singleton}.
	 * </p>
	 * 
	 * @return The {@link Set} can be unmodifiable, if it was returned from the cache.
	 */
	public Set<TLClass> getGlobalClasses(TLModel tlModel) {
		return computeGlobalClasses(tlModel);
	}

	/** Computes the data for {@link #getGlobalClasses(TLModel)}. */
	protected Set<TLClass> computeGlobalClasses(TLModel tlModel) {
		return TLModelUtil.getAllGlobalClassesUncached(tlModel);
	}

	/**
	 * Retrieves the {@link IconProvider} for a given {@link TLType}.
	 * 
	 * @see TLDynamicIcon#getIconProvider()
	 */
	public IconProvider getIconProvider(TLType type) {
		return computeIconProvider(type);
	}

	/**
	 * Looks up the first {@link TLDynamicIcon} annotation in the primary generalization hierarchy
	 * and builds an {@link IconProvider} for the given type.
	 * 
	 * @see #getIconProvider(TLType)
	 */
	protected IconProvider computeIconProvider(TLType type) {
		while (type != null) {
			TLDynamicIcon dynamicPresentation = type.getAnnotation(TLDynamicIcon.class);
			if (dynamicPresentation != null) {
				IconProvider dynamic = TypedConfigUtil.createInstance(dynamicPresentation.getIconProvider());
				IconProvider fallback = StaticIconProvider.getInstance(getStaticPresentation(type));
				return new ProxyIconProvider(dynamic, fallback);
			}
			InstancePresentation staticPresentation = type.getAnnotation(InstancePresentation.class);
			if (staticPresentation != null) {
				// Defining static icons on a sub-class overrides a potential dynamic annotation on
				// a super class.
				return StaticIconProvider.getInstance(staticPresentation);
			}

			type = TLModelUtil.getPrimaryGeneralization(type);
		}

		return IconProvider.NONE;
	}

	private InstancePresentation getStaticPresentation(TLType type) {
		while (type != null) {
			InstancePresentation annotation = type.getAnnotation(InstancePresentation.class);
			if (annotation != null) {
				return annotation;
			}

			type = TLModelUtil.getPrimaryGeneralization(type);
		}
		return null;
	}

	/**
	 * Retrieves the {@link ValueColorProvider} for a given {@link TLType}.
	 * 
	 * @see TLDynamicColor#getColorProvider()
	 */
	public ValueColorProvider getColorProvider(TLType type) {
		return computeColorProvider(type);
	}

	/**
	 * Builds the {@link ValueColorProvider} the {@link TLDynamicColor} annotation of the given type
	 * configures, {@link ValueColorProvider#NONE} for a type without that annotation.
	 * 
	 * @see #getColorProvider(TLType)
	 */
	protected ValueColorProvider computeColorProvider(TLType type) {
		TLDynamicColor annotation = type.getAnnotation(TLDynamicColor.class);
		if (annotation == null) {
			return ValueColorProvider.NONE;
		}
		return TypedConfigUtil.createInstance(annotation.getColorProvider());
	}

	/**
	 * Retrieves the {@link TooltipProvider} for a given {@link TLType}.
	 */
	public TooltipProvider getTooltipProvider(TLType type) {
		return computeTooltipProvider(type);
	}

	/**
	 * Looks up the first {@link TLTooltip} annotation in the primary generalization hierarchy and
	 * builds an {@link TooltipProvider} for the given type.
	 */
	protected TooltipProvider computeTooltipProvider(TLType type) {
		while (type != null) {
			TLTooltip annotation = type.getAnnotation(TLTooltip.class);
			if (annotation != null) {
				TooltipProvider provider = TypedConfigUtil.createInstance(annotation.getTooltipProvider());
				return provider;
			}

			type = TLModelUtil.getPrimaryGeneralization(type);
		}

		return SimpleTooltipProvider.INSTANCE;
	}

	/**
	 * Retrieves the {@link LabelProvider} for a given {@link TLType}.
	 */
	public LabelProvider getLabelProvider(TLType type) {
		return computeLabelProvider(type);
	}

	/**
	 * Looks up the first {@link TLLabel} annotation in the primary generalization hierarchy and
	 * builds an {@link LabelProvider} for the given type.
	 */
	protected LabelProvider computeLabelProvider(final TLType type) {
		TLType anchestorType = type;
		while (anchestorType != null) {
			TLLabel annotation = anchestorType.getAnnotation(TLLabel.class);
			if (annotation != null) {
				LabelProvider provider = TypedConfigUtil.createInstance(annotation.getLabelProvider());
				return provider;
			}

			if (anchestorType instanceof TLStructuredType structuredType) {
				TLIDColumn idColumn = structuredType.getAnnotation(TLIDColumn.class);
				if (idColumn != null) {
					TLStructuredTypePart idColumnPart = structuredType.getPart(idColumn.getValue());

					if (idColumnPart != null) {
						return new IDColumnLabelProvider(idColumnPart);
					}
				}
			}

			anchestorType = TLModelUtil.getPrimaryGeneralization(anchestorType);
		}

		if (type instanceof TLStructuredType structuredType) {
			TLStructuredTypePart namePart = structuredType.getPart(TLNamed.NAME_ATTRIBUTE);
			if (namePart != null) {
				return new IDColumnLabelProvider(namePart);
			}
		}

		return new SimpleLabelProvider(type);
	}

	/**
	 * Determines which storage strategies exists for composition references with the given target
	 * type.
	 */
	public CompositionStorages getCompositionStorages(TLClass type) {
		Set<TargetTable> targets = new HashSet<>();
		Set<SourceTable> sources = new HashSet<>();
		Set<LinkTable> links = new HashSet<>();
		doForAllCompositionReferences(type.getModel(), reference -> {
			TLType targetType = reference.getType();
			if (!TLModelUtil.isCompatibleType(targetType, type)) {
				return;
			}
			CompositeStorage storage = (CompositeStorage) reference.getStorageImplementation();
			ContainerStorage container = storage.getContainerStorage(reference);
			if (container instanceof SourceTable) {
				sources.add((SourceTable) container);
			} else if (container instanceof TargetTable) {
				targets.add((TargetTable) container);
			} else {
				links.add((LinkTable) container);
			}

		});
		return CompositionStoragesImpl.newInstance(links, sources, targets);

	}

	/**
	 * Navigates through the given {@link TLModel} and executes the given callback for all composite
	 * references of non abstract {@link TLClass}.
	 *
	 * @param model
	 *        The {@link TLModel} to navigate.
	 * @param callback
	 *        Handler for the visited {@link TLReference}.
	 */
	protected void doForAllCompositionReferences(TLModel model, Consumer<TLReference> callback) {
		for (TLModule module : model.getModules()) {
			for (TLType type : module.getTypes()) {
				if (type.getModelKind() != ModelKind.CLASS) {
					continue;
				}
				TLClass tlClass = (TLClass) type;
				if (tlClass.isAbstract()) {
					continue;
				}
				for (TLModelPart part : tlClass.getAllParts()) {
					if (part.getModelKind() != ModelKind.REFERENCE) {
						continue;
					}
					TLReference reference = (TLReference) part;
					if (reference.isAbstract()) {
						continue;
					}
					if (!reference.getEnd().isComposite()) {
						continue;
					}
					callback.accept(reference);
				}
			}
		}
	}

	/**
	 * Determines the first overrides of the given abstract part which are not abstract.
	 *
	 * @param <T>
	 *        implementation type of the part.
	 * @param part
	 *        Abstract {@link TLStructuredTypePart} to get overrides for.
	 * 
	 * @throws IllegalArgumentException
	 *         if the given part is not {@link TLStructuredTypePart#isAbstract()}.
	 */
	public <T extends TLStructuredTypePart> Set<T> getDirectConcreteOverrides(T part) {
		if (!part.isAbstract()) {
			throw new IllegalArgumentException(
				"Direct overrides just exist for abstract parts: " + TLModelUtil.qualifiedName(part));
		}
		TLStructuredType owner = part.getOwner();
		if (owner instanceof TLClass) {
			Set<TLStructuredTypePart> result = new HashSet<>();
			collectDirectConcreteOverrides(result::add, (TLClass) owner, part.getName());
			@SuppressWarnings("unchecked") // All overrides are of the same type.
			Set<T> typeSafe = (Set<T>) result;
			return typeSafe;
		} else {
			return Collections.emptySet();
		}
	}

	/**
	 * Navigates (recursively) throw the specialization hierarchy of the given type and adds the
	 * first non-abstract parts with the given name to the given sink.
	 */
	protected void collectDirectConcreteOverrides(Consumer<? super TLStructuredTypePart> sink, TLClass type,
			String name) {
		for (TLClass specialization : type.getSpecializations()) {
			TLStructuredTypePart part = specialization.getPart(name);
			if (part.getOwner() == specialization) {
				// locally overridden
				if (part.isAbstract()) {
					collectDirectConcreteOverrides(sink, specialization, name);
				} else {
					sink.accept(part);
				}
			} else {
				// not locally defined;
				collectDirectConcreteOverrides(sink, specialization, name);
			}
		}
	}

	/**
	 * The {@link TLObjectInitializer}s that are attached to the given type or any supertype.
	 */
	public List<TLObjectInitializer> getInitializers(TLStructuredType type) {
		return TLAnnotations.getInitializers(type);
	}

	/**
	 * The {@link FullTextExtractor} for the values of the given attribute.
	 * 
	 * @see TLAnnotations#getFullTextExtractor(TLStructuredTypePart)
	 */
	public FullTextExtractor getFullTextExtractor(TLStructuredTypePart part) {
		return TLAnnotations.getFullTextExtractor(part);
	}

	/**
	 * The {@link TLLifecycleHandler}s that are attached to the given type or any supertype.
	 * 
	 * @see TLAnnotations#getLifecycleHandlers(TLStructuredType)
	 */
	public List<TLLifecycleHandler> getLifecycleHandlers(TLStructuredType type) {
		return TLAnnotations.getLifecycleHandlers(type);
	}

	/**
	 * The {@link DefaultProvider}s of the parts of the given type, which are applied to a newly
	 * created instance of that type.
	 * 
	 * <p>
	 * The result contains an entry for each non-derived part of {@link TLStructuredType#getAllParts()}
	 * for which {@link DisplayAnnotations#getDefaultProvider(TLStructuredTypePart)} resolves a
	 * provider, in the order of {@link TLStructuredType#getAllParts()}.
	 * </p>
	 * 
	 * @param type
	 *        The type whose parts are inspected.
	 * @return An unmodifiable list of {@link PartDefault} entries.
	 * 
	 * @implNote For a persistent part, the {@link DefaultProvider} resolved by
	 *           {@link DisplayAnnotations#getDefaultProvider(TLStructuredTypePart)} is already a
	 *           single instance cached at the part's knowledge item, so sharing one provider instance
	 *           per part for all created objects is consistent with the per-part resolution.
	 */
	public List<PartDefault> getDefaultProviders(TLStructuredType type) {
		List<PartDefault> result = new ArrayList<>();
		for (TLStructuredTypePart part : type.getAllParts()) {
			if (part.isDerived()) {
				// For safety reasons, ignore default value annotations on derived attributes.
				continue;
			}
			DefaultProvider provider = DisplayAnnotations.getDefaultProvider(part);
			if (provider == null) {
				continue;
			}
			result.add(new PartDefault(part, provider));
		}
		return Collections.unmodifiableList(result);
	}

	/**
	 * A part of a type together with the {@link DefaultProvider} creating its default value.
	 * 
	 * @param part
	 *        The part receiving the default value.
	 * @param provider
	 *        The {@link DefaultProvider} computing the default value of {@link #part()}.
	 * 
	 * @see TLModelOperations#getDefaultProviders(TLStructuredType)
	 */
	public record PartDefault(TLStructuredTypePart part, DefaultProvider provider) {
		// Pure data.
	}

	/**
	 * Collection of exiting storage strategies for a composition references.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	public interface CompositionStorages {

		/**
		 * All {@link TargetTable} strategies.
		 */
		Set<TargetTable> storedInTarget();

		/**
		 * All {@link SourceTable} strategies.
		 */
		Set<SourceTable> storedInSource();

		/**
		 * All {@link LinkTables} strategies.
		 */
		Set<LinkTable> storedInLink();

	}

	/**
	 * Simple implementation of {@link CompositionStorages}.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	protected static class CompositionStoragesImpl implements CompositionStorages {

		private final Set<LinkTable> _links;

		private final Set<SourceTable> _sources;

		private final Set<TargetTable> _targets;

		/**
		 * Creates a {@link CompositionStoragesImpl} with empty {@link #storedInLink()},
		 * {@link #storedInSource()} and {@link #storedInTarget()}.
		 */
		public CompositionStoragesImpl() {
			this(new HashSet<>(), new HashSet<>(), new HashSet<>());
		}

		/**
		 * Creates a {@link CompositionStoragesImpl} with the given values for
		 * {@link #storedInLink()}, {@link #storedInSource()} and {@link #storedInTarget()}.
		 */
		public CompositionStoragesImpl(Set<LinkTable> links, Set<SourceTable> sources, Set<TargetTable> targets) {
			_links = links;
			_sources = sources;
			_targets = targets;
		}

		/**
		 * Creates a new {@link CompositionStorages} instance with unmodifiable versions of the
		 * given values.
		 */
		public static CompositionStorages newInstance(Set<LinkTable> links, Set<SourceTable> sources,
				Set<TargetTable> targets) {
			return new CompositionStoragesImpl(minimizeAndStabilize(links), minimizeAndStabilize(sources),
				minimizeAndStabilize(targets));
		}

		private static <T> Set<T> minimizeAndStabilize(Set<T> in) {
			switch (in.size()) {
				case 0:
					return Collections.emptySet();
				case 1:
					return Collections.singleton(in.iterator().next());
				default:
					return ImmutableSet.copyOf(in);
			}
		}

		@Override
		public Set<TargetTable> storedInTarget() {
			return _targets;
		}

		@Override
		public Set<SourceTable> storedInSource() {
			return _sources;
		}

		@Override
		public Set<LinkTable> storedInLink() {
			return _links;
		}

	}

}
