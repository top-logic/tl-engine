/*
 * SPDX-FileCopyrightText: 2001 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.boundsec.manager;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import com.top_logic.element.boundsec.manager.rule.BaseObjects;
import com.top_logic.element.boundsec.manager.rule.PathElement;
import com.top_logic.element.boundsec.manager.rule.RoleRule;
import com.top_logic.element.boundsec.manager.rule.RuleHistory;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.tool.boundsec.BoundObject;

/**
 * Static utilities for {@link ElementAccessManager}.
 * 
 * @author <a href="mailto:tsa@top-logic.com">tsa</a>
 */
public class ElementAccessHelper {

    private ElementAccessHelper() {
        super();
    }

	/**
	 * Collects all base objects of the given {@link RoleRule} when the given {@link TLReference} of
	 * the given object has changed.
	 * 
	 * @param obj
	 *        The object which has changed values.
	 * @param part
	 *        The part whose value has changed.
	 * @param partValue
	 *        Supplier delivering values for the part. When the part is a multiple reference, then
	 *        the part value may not deliver all values.
	 */
	public static BaseObjects<Set<BoundObject>> navigateRoleRuleBackwards(RoleRule rule, TLObject obj,
			TLStructuredTypePart part, Supplier<?> partValue) {

		List<PathElement> path = rule.getPath();

		List<Integer> partIndexes = new ArrayList<>();
		// locate the meta attribute, may appear more than once
		for (int i = 0, thePathLength = path.size(); i < thePathLength; i++) {
			PathElement elt = path.get(i);
			if (elt.getRelevantParts().contains(part)) {
				partIndexes.add(Integer.valueOf(i));
			}
		}

		return navigateRoleRuleBackwards(rule, obj, part, partValue, partIndexes);
	}

	private static BaseObjects<Set<BoundObject>> navigateRoleRuleBackwards(RoleRule rule, TLObject base,
			TLStructuredTypePart part,
			Supplier<?> partValue, List<Integer> indexes) {
		List<PathElement> path = rule.getPath();
		Set<BoundObject> theResult = new HashSet<>();
		for (Integer index : indexes) {
			int idx = index.intValue();
			PathElement thePE = path.get(idx);
			BaseObjects<? extends Collection<? extends TLObject>> theWrapper = thePE.getPathBase(base, part, partValue);
			if (theWrapper.isAll()) {
				return BaseObjects.all();
			}
			Collection<? extends TLObject> sources = theWrapper.get();
			for (int pos = idx - 1; pos >= 0; pos--) {
				Set<TLObject> newSources = new HashSet<>();
				PathElement newPE = path.get(pos);
				for (TLObject source : sources) {
					BaseObjects<? extends Collection<? extends TLObject>> baseObjects = newPE.getSources(source);
					if (baseObjects.isAll()) {
						return BaseObjects.all();
					}
					newSources.addAll(baseObjects.get());
				}
				sources = newSources;
			}
			addCurrentObjects(sources, theResult);
		}

		// Filter the objects that do not fit the meta object / meta element of the rule
		for (Iterator<BoundObject> theIt = theResult.iterator(); theIt.hasNext();) {
			BoundObject theObject = theIt.next();
			if (!(rule.matches(theObject))) {
				theIt.remove();
			}
		}

		return BaseObjects.of(theResult);
	}

	/**
	 * Gets a set with the given type and all specializations.
	 *
	 * @param aMetaElement
	 *        the type to get all specializations from
	 * @return The given type and all its specializations.
	 */
    public static Set<TLClass> getAllSubMetaElements(TLClass aMetaElement) {
        if (aMetaElement == null) return Collections.emptySet();
        Set<TLClass> theResult = new HashSet<>();
        theResult.add(aMetaElement);
		Iterator<TLClass> it = aMetaElement.getSpecializations().iterator();
        while (it.hasNext()) {
			Set<TLClass> theSet = getAllSubMetaElements(it.next());
            theResult.addAll(theSet);
        }
        return theResult;
    }
    
	/**
	 * Adds the objects on which a rule must be re-evaluated, when the incremental update of the
	 * security storage navigates the path of the rule backwards to the given objects.
	 *
	 * <p>
	 * The security storage holds the roles of the current objects, and a full rebuild evaluates the
	 * rules on current objects only. A backward navigation may reach a historic version, e.g. over
	 * an anchor step. Such a version stands for its current object: evaluated on the version, the
	 * rule would store the roles of the version for the identity of the object, so that they hold
	 * for the current object, too. A version whose object no longer exists is skipped.
	 * </p>
	 *
	 * @param objects
	 *        The objects reached by the backward navigation.
	 * @param out
	 *        Receives the current objects.
	 */
	@SuppressWarnings("unchecked")
	public static <T> void addCurrentObjects(Collection<? extends TLObject> objects, Collection<T> out) {
		for (TLObject object : objects) {
			TLObject current = RuleHistory.isHistoric(object) ? WrapperHistoryUtils.getCurrent(object) : object;
			if (current != null) {
				out.add((T) current);
			}
		}
	}

	/**
	 * Converts a given collection in a more concise representation.
	 * 
	 * @param input
	 *        the collection to shrink
	 * @return a collection containing the same elements but in a more concise container.
	 * 
	 * @since 5.7.4
	 */
	public static <T> Collection<T> shrink(Collection<T> input) {
		int size = input.size();

		if (size == 0) {
			return Collections.emptySet();
		} else if (size < 6) {
			return new ArrayList<>(input);
		} else {
			return input;
		}
	}

}
