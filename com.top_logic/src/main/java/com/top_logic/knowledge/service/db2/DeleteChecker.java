/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.knowledge.service.db2;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.model.ModelKind;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLType;
import com.top_logic.model.access.DeleteConstraint;
import com.top_logic.model.annotate.persistency.TLDeleteConstraints;
import com.top_logic.model.annotate.util.ToConstraintMessage;
import com.top_logic.model.security.DiscoverRight;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.tool.execution.I18NConstants;
import com.top_logic.util.error.TopLogicException;

/**
 * Algorithm for applying annotated {@link DeleteConstraint}s to potentially large sets of objects
 * to be deleted.
 * 
 * <p>
 * An object must not be deleted, if it {@link TLObject#tDeleteVeto() vetoes} its deletion, or if one
 * of the {@link TLDeleteConstraints} annotated to its type or - unless
 * {@link TLDeleteConstraints#getOverride() overridden} - to a generalization of its type does.
 * </p>
 *
 * @see DeleteChecker#DeleteChecker(Iterable)
 * @see #checkAll()
 * @see #findVeto()
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class DeleteChecker {
	private final Iterable<? extends TLObject> _deletions;

	private final Map<TLStructuredType, List<DeleteConstraint>> _localConstraints = new HashMap<>();

	private final Map<TLStructuredType, Function<TLObject, Optional<ResKey>>> _checks = new HashMap<>();

	/**
	 * Creates a {@link DeleteChecker} for checking single objects one after another.
	 *
	 * <p>
	 * The constraints of a type are created when the first object of the type is checked, and used
	 * for all further ones. A change of the model that happens later is not seen.
	 * </p>
	 *
	 * @see #findVeto(TLObject)
	 */
	public DeleteChecker() {
		this(Collections.emptyList());
	}

	/**
	 * Creates a {@link DeleteChecker} that is able to check all given objects.
	 *
	 * @param deletions
	 *        All objects to analyze.
	 * @see #checkAll()
	 * @see #findVeto()
	 */
	public DeleteChecker(Iterable<? extends TLObject> deletions) {
		_deletions = deletions;
		analyzeTypes();
	}

	private void analyzeTypes() {
		for (TLObject deleted : _deletions) {
			TLStructuredType type = checkedType(deleted);
			if (type != null) {
				_checks.computeIfAbsent(type, this::createCheck);
			}
		}
	}

	private Collection<? extends TLStructuredType> relevantGeneralizations(TLStructuredType type) {
		if (type.getModelKind() == ModelKind.CLASS) {
			return relevantGeneralizations((TLClass) type);
		} else {
			return Collections.singleton(type);
		}
	}

	private Collection<? extends TLStructuredType> relevantGeneralizations(TLClass type) {
		LinkedHashSet<TLStructuredType> result = new LinkedHashSet<>();
		fillRelevantGeneralizations(result, type);
		return result;
	}

	private void fillRelevantGeneralizations(LinkedHashSet<TLStructuredType> result, TLClass type) {
		if (result.contains(type)) {
			return;
		}
		result.add(type);

		if (!isOverride(type)) {
			for (TLClass generalization : type.getGeneralizations()) {
				fillRelevantGeneralizations(result, generalization);
			}
		}
	}

	private boolean isOverride(TLType specialization) {
		TLDeleteConstraints annotation = annotation(specialization);
		if (annotation == null) {
			return false;
		}
		return annotation.getOverride();
	}

	/**
	 * Invokes the check for all objects passed to the constructor.
	 *
	 * @throws TopLogicException
	 *         If one of the objects must not be deleted, see {@link #findVeto()}.
	 */
	public void checkAll() {
		Optional<ResKey> veto = findVeto();
		if (veto.isPresent()) {
			throw new TopLogicException(veto.get());
		}
	}

	/**
	 * Searches the objects passed to the constructor for one that must not be deleted.
	 *
	 * @return The reason why the first such object must not be deleted, {@link Optional#empty()} if
	 *         all of them can be deleted. Among several objects, the reason
	 *         {@link #namedVeto(TLObject, ResKey) names} the object. A link that is deleted together
	 *         with an object using it is no further object.
	 */
	public Optional<ResKey> findVeto() {
		for (TLObject deleted : _deletions) {
			Optional<ResKey> veto = findVeto(deleted);
			if (veto.isPresent()) {
				return hasSeveralObjects() ? Optional.of(namedVeto(deleted, veto.get())) : veto;
			}
		}
		return Optional.empty();
	}

	private boolean hasSeveralObjects() {
		int objects = 0;
		for (TLObject deleted : _deletions) {
			if (checkedType(deleted) != null && ++objects > 1) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The given reason with the name of the object it is about, for the refusal of a deletion of
	 * several objects.
	 *
	 * <p>
	 * An object that the current user may not discover is replaced by a placeholder, also while the
	 * security checks are switched off.
	 * </p>
	 *
	 * @param object
	 *        The object that must not be deleted.
	 * @param veto
	 *        The reason, see {@link #findVeto(TLObject)}.
	 */
	public static ResKey namedVeto(TLObject object, ResKey veto) {
		ResKey named = I18NConstants.ERROR_DELETE_REFUSED__OBJECT_REASON.fill(object, veto);
		if (!SecurityConfigurationService.Module.INSTANCE.isActive()) {
			// Without the service, there are no access rights to respect.
			return named;
		}
		KnowledgeItem item = object.tTransient() ? null : object.tHandle();
		if (item != null) {
			// The deletion has already cleared references the access rights may depend on.
			ResKey masked = item.getKnowledgeBase()
				.withoutModifications(() -> object.tValid() ? maskForUser(named) : null);
			if (masked != null) {
				return masked;
			}
		}
		return maskForUser(named);
	}

	private static ResKey maskForUser(ResKey message) {
		return DiscoverRight.asCurrentUser(() -> ToConstraintMessage.maskUndiscoverable(message));
	}

	/**
	 * Checks whether the given object must not be deleted.
	 *
	 * @return The reason why the object must not be deleted, {@link Optional#empty()} if it can be
	 *         deleted.
	 */
	public Optional<ResKey> findVeto(TLObject obj) {
		TLStructuredType type = checkedType(obj);
		if (type == null) {
			return Optional.empty();
		}
		return _checks.computeIfAbsent(type, this::createCheck).apply(obj);
	}

	/**
	 * The type whose constraints apply to the given object, <code>null</code> if the object is not
	 * checked.
	 */
	private static TLStructuredType checkedType(TLObject obj) {
		TLStructuredType type = obj.tType();
		if (type == null || !type.tValid()) {
			// In the process of setting up the system, table types have not yet been created,
			// therefore, they cannot be returned from legacy objects. If an object is being
			// deleted together with it's type, the type also can no longer be accessed.
			return null;
		}
		return type;
	}

	private Function<TLObject, Optional<ResKey>> createCheck(TLStructuredType type) {
		Collection<? extends TLStructuredType> generalizations = relevantGeneralizations(type);
		buildLocalConstraints(generalizations);
		return toCheck(constraints(generalizations));
	}

	private Function<TLObject, Optional<ResKey>> toCheck(List<DeleteConstraint> constraints) {
		return obj -> {
			Optional<ResKey> objectVeto = obj.tDeleteVeto();
			if (objectVeto.isPresent()) {
				return objectVeto;
			}
			for (DeleteConstraint constraint : constraints) {
				Optional<ResKey> veto = constraint.getDeleteVeto(obj);
				if (veto.isPresent()) {
					return veto;
				}
			}
			return Optional.empty();
		};
	}

	private List<DeleteConstraint> constraints(Collection<? extends TLStructuredType> generalizations) {
		List<DeleteConstraint> result = new ArrayList<>();
		for (TLStructuredType type : generalizations) {
			result.addAll(_localConstraints.get(type));
		}
		return result;
	}

	private void buildLocalConstraints(Collection<? extends TLStructuredType> generalizations) {
		for (TLStructuredType type : generalizations) {
			if (_localConstraints.containsKey(type)) {
				continue;
			}
			_localConstraints.put(type, createLocalConstraints(type));
		}
	}

	private List<DeleteConstraint> createLocalConstraints(TLStructuredType type) {
		if (type == null) {
			return Collections.emptyList();
		}

		TLDeleteConstraints annotation = annotation(type);
		if (annotation == null) {
			return Collections.emptyList();
		}

		List<DeleteConstraint> constraints = TypedConfiguration.getInstanceList(
			SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, annotation.getValue());
		return constraints;
	}

	private TLDeleteConstraints annotation(TLType type) {
		return type.getAnnotation(TLDeleteConstraints.class);
	}
}