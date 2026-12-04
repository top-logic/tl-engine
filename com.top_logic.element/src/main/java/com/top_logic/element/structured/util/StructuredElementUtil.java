/*
 * SPDX-FileCopyrightText: 2009 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.structured.util;

import static com.top_logic.basic.shared.collection.factory.CollectionFactoryShared.*;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

import com.top_logic.basic.CollectionUtil;
import com.top_logic.element.model.DynamicModelService;
import com.top_logic.element.model.ModelFactory;
import com.top_logic.element.structured.StructuredElement;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;

/**
 * Static functions operating on {@link StructuredElement}s.
 * 
 * @author     <a href="mailto:kha@top-logic.com">kha</a>
 */
public abstract class StructuredElementUtil {
    
    /**
     * Compute the smallest (lowest) common element that is in elements or parent for the elements.
     * 
     * @return null in case of empty or null elements and for elements in disjunct trees.
     */
    public static StructuredElement lowestCommonParent(Collection<StructuredElement> elements) {
        if (elements == null) {
            return null;
        }
        int size = elements.size();
        if (size == 0) {
            return null;
        }
        if (size == 1) {
            return CollectionUtil.getFirst(elements);
        }
        
        Iterator<StructuredElement> theElements = elements.iterator();  
        
        // Create pathToParent for stl.
        StructuredElement stl = theElements.next();
        assert stl != null;
        ArrayList<StructuredElement> pathToParent = new ArrayList<>(); 
        while (stl != null) {
            pathToParent.add(stl);
            stl = stl.getParent();
        }
        
        while (theElements.hasNext()) {
            stl = theElements.next();
            assert stl != null;
            while (stl != null) {
                int indexInParentPath = pathToParent.indexOf(stl);
                if (indexInParentPath < 0) { // Not in common path
                    stl = stl.getParent();
                    continue;
                } 
                // remove all elements that are not common.
                while (indexInParentPath > 0) {
                    pathToParent.remove(0);
                    indexInParentPath--;
                }
                break;
            }
            if (stl == null) { 
                return null; // No Common parent
            }
        }
        assert !pathToParent.isEmpty();
        return pathToParent.get(0);
    }

    /**
     * Compute the Common Set of {@link StructuredElement#getStructureContext()}. for elements.
     * 
     * @return EMPTY_SET in case of empty or null elements, the root element etc.
     *         the returned list may be immutable 
     */
    public static Set<StructuredElement> commonStructureContexts(Collection<StructuredElement> elements) {
        int size ;
        if ((elements == null) || 0 == (size = elements.size())) {
            return Collections.emptySet();
        }
        if (size == 1) {
            StructuredElement theElement = CollectionUtil.getFirst(elements);
            if (!theElement.isRoot()) {
                return Collections.singleton(theElement.getStructureContext());
            }
        }
        Iterator<StructuredElement> theElements = elements.iterator();  
        Set<StructuredElement>      result      = new HashSet<>();
        while (theElements.hasNext()) {
            StructuredElement stl = theElements.next();
            assert stl != null;
            if (stl.isRoot() || result.contains(stl)) {
                continue;
            }
            result.add(stl.getStructureContext());
        }
        return result;
    }

	/**
	 * Resolve the type of a child of the given parent element.
	 * 
	 * @param parent
	 *        The parent under which the child would be. Is not allowed to be null.
	 * @param childType
	 *        The name of the type that the child would have, a type in the module of the given
	 *        parent.
	 * @return The resolved type.
	 */
	public static TLClass resolveChildType(StructuredElement parent, String childType) {
		ModelFactory factory = DynamicModelService.getFactoryFor(parent.getStructureName());
		return factory.getNodeType(childType);
	}

	/**
	 * Find all concrete sub-classes of the given class that can be instantiated.
	 * 
	 * <p>
	 * Only types defined in a {@link TLModule} are offered. A type defined in the scope of some
	 * object is only instantiated, where an application explicitly configures it.
	 * </p>
	 * 
	 * @param type
	 *        The base class.
	 * @return All concrete subclasses of the given class (including the class itself, if it is
	 *         concrete) that are defined in a {@link TLModule}.
	 */
	public static Set<TLClass> getSubclassesForInstantiation(TLClass type) {
		Set<TLClass> result = set();
		collectPotentialInstantiationTypes(result, type);
		return result;
	}

	private static void collectPotentialInstantiationTypes(Set<TLClass> result, TLClass type) {
		if (!type.isAbstract() && type.getScope() instanceof TLModule) {
			result.add(type);
		}
		for (TLClass subtype : type.getSpecializations()) {
			collectPotentialInstantiationTypes(result, subtype);
		}
	}

	/**
	 * The recursive list of parents.
	 * <p>
	 * The first element is the direct parent. The last element is the root. If the given element is
	 * the root, the list is therefore empty.
	 * </p>
	 * 
	 * @param element
	 *        Is not allowed to be null.
	 * @return Never null. A new, mutable and resizable {@link List}.
	 */
	public static List<StructuredElement> getParents(StructuredElement element) {
		List<StructuredElement> parents = list();
		StructuredElement parent = element.getParent();
		while (parent != null) {
			parents.add(parent);
			parent = parent.getParent();
		}
		return parents;
	}

}
