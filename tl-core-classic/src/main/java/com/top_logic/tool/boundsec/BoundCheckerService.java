/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tool.boundsec;

import static java.util.stream.Collectors.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.col.Mapping;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.Location;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.module.ManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.AccessControlCategory;
import com.top_logic.basic.shared.collection.CollectionUtilShared;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.meta.MOClass;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.wrap.Wrapper;
import com.top_logic.mig.html.layout.ComponentName;
import com.top_logic.mig.html.layout.LayoutComponent;
import com.top_logic.mig.html.layout.MainLayout;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLScope;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.util.TLContext;

/**
 * Lookup of the components that are responsible for displaying objects, and access checks based on
 * these components.
 * 
 * <p>
 * A component declares the types of the objects it is responsible for in
 * {@link com.top_logic.mig.html.layout.LayoutComponent.Config#getDefaultFor()}.
 * </p>
 * 
 * <p>
 * The class can be overridden to modify the lookup and the checks as needed by applications.
 * </p>
 */
@Label("Component access checks")
@ServiceCategory.Of(AccessControlCategory.class)
public class BoundCheckerService extends ManagedClass {

	/**
	 * Separator for type name and {@link BoundCommandGroup} name in {@code defaultFor} XML
	 * attribute.
	 * 
	 * @see com.top_logic.mig.html.layout.LayoutComponent.Config#getDefaultFor()
	 */
	public static final String BCG_SEPARATOR = ":";

	/**
	 * Wildcard for {@link BoundCommandGroup} name in {@code defaultFor} XML attribute.
	 * 
	 * @see com.top_logic.mig.html.layout.LayoutComponent.Config#getDefaultFor()
	 */
	public static final String BCG_DEFAULT = "*";

	/**
	 * Configuration of the {@link BoundCheckerService}.
	 */
	public interface Config extends ServiceConfiguration<BoundCheckerService> {
		// No additional properties.
	}

	private final Map<Location, Map<String, Collection<ComponentName>>> _boundCheckerCache =
		Collections.synchronizedMap(new HashMap<>());

	/**
	 * Creates a {@link BoundCheckerService} from configuration.
	 * 
	 * @param context
	 *        {@link InstantiationContext} to instantiate sub configurations.
	 * @param config
	 *        Configuration for this {@link BoundCheckerService}.
	 */
	@CalledByReflection
	public BoundCheckerService(InstantiationContext context, Config config) {
		super(context, config);
	}

    /**
     * Get the default {@link com.top_logic.tool.boundsec.BoundChecker}.
     * @param  anObject	the object to be checked
     *
     * @return the default {@link com.top_logic.tool.boundsec.BoundChecker}
     */
	public final BoundChecker getDefaultChecker(MainLayout rootLayout, BoundObject anObject) {
    	return this.getDefaultChecker(rootLayout, anObject, null);
    }
    
	/**
	 * Determines the default {@link BoundChecker} for the given Object and the given
	 * {@link BoundCommandGroup}.
	 * @param o
	 *        The object to get default checker for. May be <code>null</code>.
	 * 
	 * @return The default checker for the given object or <code>null</code> if none can be found.
	 */
	public final BoundChecker getDefaultBoundChecker(MainLayout rootLayout, Object o, BoundCommandGroup commandGroup) {
		if (o == null || o instanceof BoundObject) {
			return getDefaultChecker(rootLayout, (BoundObject) o, commandGroup);
		} else {
			Collection<? extends BoundChecker> checkersForType = getDefaultCheckers(o, commandGroup);
			if (checkersForType.isEmpty()) {
				return null;
			} else {
				return checkersForType.iterator().next();
			}
		}
	}

	/**
	 * Get the default {@link com.top_logic.tool.boundsec.BoundChecker}s.
	 *
	 * @param o
	 *        the object to be checked
	 * @param commandGroup
	 *        the command group to be checked on the object. May be <code>null</code>.
	 * @return the default {@link com.top_logic.tool.boundsec.BoundChecker}s
	 */
	public Collection<? extends BoundChecker> getDefaultCheckers(Object o, BoundCommandGroup commandGroup) {
		List<String> types = getBoundCheckerDefaultTypes(o);
		switch(types.size()) {
			case 0:
				return Collections.emptyList();
			case 1: 
				return getDefaultCheckers(types.get(0), commandGroup);
			default:
				Collection<BoundChecker> checkersForType = Collections.emptySet();
				for (String type : types) {
					Collection<? extends BoundChecker> defaultCheckers = getDefaultCheckers(type, commandGroup);
					if (defaultCheckers.isEmpty()) {
						continue;
					}
					if (checkersForType.isEmpty()) {
						checkersForType = new HashSet<>();
					}
					checkersForType.addAll(defaultCheckers);
				}
				return checkersForType;
		}
	}

	/**
	 * Get the default {@link com.top_logic.tool.boundsec.BoundChecker}s for the given type and the
	 * read command group.
	 *
	 * @see #getDefaultCheckersForType(TLClass, BoundCommandGroup)
	 */
	public final Collection<? extends BoundChecker> getDefaultCheckersForType(TLClass type) {
		return getDefaultCheckersForType(type, SimpleBoundCommandGroup.READ);
	}

	/**
	 * Get the default {@link com.top_logic.tool.boundsec.BoundChecker}s for the given type.
	 *
	 * @param type
	 *        The {@link TLClass} of the objects to be checked.
	 * @param aBCG
	 *        The {@link BoundCommandGroup command group} to be checked on the object
	 * @return the default {@link com.top_logic.tool.boundsec.BoundChecker}s.
	 */
	public Collection<? extends BoundChecker> getDefaultCheckersForType(TLClass type, BoundCommandGroup aBCG) {
		return getDefaultCheckers(getCheckerTypeForType(type), aBCG);
	}

	private Collection<? extends BoundChecker> getDefaultCheckers(String aType, BoundCommandGroup aBCG) {
    	
    	BoundChecker theRoot    = getRootChecker();
    	
    	// context is available, get the "live" checkers
    	if (theRoot != null) {
    		return getBoundHandlers(aType, theRoot, aBCG);
    	}
    	// no context, get cached PersBoundCheckers
		else {
			return Collections.emptyList();
		}
    	
    }
    
    /**
	 * Get the default {@link com.top_logic.tool.boundsec.BoundChecker}.
	 * 
	 * @param anObject
	 *        the object to be checked
	 * @param aBCG
	 *        the command group to be checked on the object
	 *
	 * @return the default {@link com.top_logic.tool.boundsec.BoundChecker}. May be
	 *         <code>null</code>.
	 */
    public BoundChecker getDefaultChecker(MainLayout rootLayout, BoundObject anObject, BoundCommandGroup aBCG) {

        if (anObject == null) {
			return null;
        }

        BoundChecker theChecker = null;
		Collection<BoundChecker> theCheckers = getBoundCheckers(anObject, (BoundChecker) rootLayout, aBCG);

        if (theCheckers != null) {
            Iterator<BoundChecker> theIter = theCheckers.iterator();

            // if size>1 return the first checker that allows the object
            while (theIter.hasNext()) {
                theChecker = theIter.next();
                boolean allow = (aBCG == null) ? BoundChecker.allowShowSecurityObject(theChecker, anObject) : BoundChecker.allowCommandOnSecurityObject(theChecker, aBCG, anObject);
                if (allow) {
                    return theChecker;
                }
            }
        }
        return theChecker; // return the last found checker or null
    }

    
    /**
     * Get the current root {@link BoundChecker}.
     * Per default this is the {@link BoundMainLayout}.
     * If no {@link BoundMainLayout} is defined, <code>null</code> will be returned.
     *
     * @return the root {@link BoundChecker}
     */
    public BoundChecker getRootChecker() {
        try {
			return TLContext.getContext().get(BoundMainLayout.ROOT_CHECKER);
        }
        catch (Exception ex) {
            return null;
        }
    }

    /**
     * Get the {@link BoundChecker}s that are registered as default for the
     * given {@link BoundObject}. Use the {@link BoundChecker}s in the checker
     * tree of {@code aChecker} to search for checkers.
     *
     * @param anObject  the {@link BoundObject}
     * @param aChecker  the {@link BoundChecker}
     * @param aBCG 		the command group to be checked
     * @return the {@link BoundChecker}s that are registered to check the
     *         most specific type of the given {@link BoundObject}
     */
	public Collection<BoundChecker> getBoundCheckers(TLObject anObject, BoundChecker aChecker, BoundCommandGroup aBCG) {
        if (aChecker == null) {
			return Collections.emptyList();
        }

		List<String> checkerTypes = this.getBoundCheckerDefaultTypes(anObject);

        // Get the components from the MainLayout that are default for the type
		Collection<BoundChecker> theCheckers = new HashSet<>();

        // search for the most specific type for which bound checkers are registered.
        // Only the checkers registered for that type are returned
		for (String checkerType : checkerTypes) {
			theCheckers.addAll(getBoundHandlers(checkerType, aChecker, aBCG));
			if (!theCheckers.isEmpty()) {
				break;
			}
        }
		if (Logger.isDebugEnabled(BoundCheckerService.class)) {
			Object typeName = (anObject != null) ? TLModelUtil.qualifiedName(anObject.tType()) : anObject;
			List<ComponentName> componentNames = theCheckers.stream()
				.map(component -> ((LayoutComponent) component).getName())
				.collect(toList());
			Logger.debug("Default for '" + typeName + "': " + componentNames, BoundCheckerService.class);
		}
        return theCheckers;
    }

	/**
	 * The {@link BoundChecker}s that are registered as default for the given type and command
	 * group.
	 * 
	 * @param aType
	 *        The qualified name of the type.
	 * @param aChecker
	 *        The {@link BoundChecker} whose component tree is searched.
	 * @param aBCG
	 *        The command group to be checked, may be {@code null}.
	 */
	protected Collection<BoundChecker> getBoundHandlers(String aType, BoundChecker aChecker,
			BoundCommandGroup aBCG) {
		Collection<ComponentName> checkerNames;
		if (aChecker instanceof MainLayout) {
			/* access cache only if given checker is the main layout. Otherwise the cache may be
			 * filled with result for MainLayout but accessed with concrete component which has less
			 * checkers. */
			MainLayout main = (MainLayout) aChecker;
			Map<String, Collection<ComponentName>> storedCache = _boundCheckerCache.get(boundCheckerCacheKey(main));
			Collection<ComponentName> cachedCheckerNames;
			if (storedCache == null) {
				storedCache = Collections.synchronizedMap(new HashMap<>());
				_boundCheckerCache.put(boundCheckerCacheKey(main), storedCache);
				cachedCheckerNames = null;
			} else {
				cachedCheckerNames = storedCache.get(aType);
			}
			if (cachedCheckerNames != null) {
				checkerNames = cachedCheckerNames;
			} else {
				checkerNames = new ArrayList<>();
				addBoundCheckers(aChecker, aBCG, aType, checkerNames, false);
				String key;
				if (aBCG != null) {
					key = aType + BCG_SEPARATOR + aBCG.getID();
				} else {
					key = aType;
				}
				if (Logger.isDebugEnabled(BoundCheckerService.class)) {
					Logger.debug("Default for '" + aType + "': " + checkerNames, BoundCheckerService.class);
				}
				storedCache.put(key, checkerNames);
			}
		} else {
			checkerNames = new ArrayList<>();
			addBoundCheckers(aChecker, aBCG, aType, checkerNames, false);
			if (checkerNames.isEmpty()) {
				// otherwise assume the user knows a proper checker to get the default from.
				// if this checker does not produce any result this may indicate a bug... better do
				// some logging.
				Logger.info("No checker found for " + aType + ". Used Checker: " + aChecker, this);
			}
		}

		if (checkerNames.isEmpty()) {
			return new ArrayList<>();
		}

		MainLayout mainLayout;
		if (aChecker instanceof LayoutComponent) {
			mainLayout = ((LayoutComponent) aChecker).getMainLayout();
		} else {
			BoundChecker rootChecker = getRootChecker();
			if (rootChecker instanceof MainLayout) {
				mainLayout = ((MainLayout) rootChecker);
			} else {
				Logger.error("No MainLayout found to get BoundCheckers", this);
				return new ArrayList<>();
			}
		}

		Collection<BoundChecker> theRawCheckers = new ArrayList<>(checkerNames.size());
		for (ComponentName theName : checkerNames) {
			BoundChecker componentByName = (BoundChecker) mainLayout.getComponentByName(theName);
			if (componentByName == null) {
				Logger.error("Component '" + theName + "' not found by name", this);
			} else {
				theRawCheckers.add(componentByName);
			}
		}

		return theRawCheckers;
	}

	private Location boundCheckerCacheKey(MainLayout main) {
		return main.getConfig().location();
	}

	/**
	 * Invalidates the {@link BoundChecker} cache for the given {@link MainLayout}.
	 */
	public void invalidateBoundCheckerCache(MainLayout main) {
		_boundCheckerCache.remove(boundCheckerCacheKey(main));
	}

    /**
	 * Add checkers that are default for the given type to the given collection
	 *
	 * @param aChecker
	 *        the checker. Must not be <code>null</code>.
	 * @param aType
	 *        the type.
	 * @param aColl
	 *        the Collection. Must not be <code>null</code>.
	 */
	private void addBoundCheckers(BoundChecker aChecker, BoundCommandGroup aBCG, String aType,
			Collection<ComponentName> aColl, boolean useCache) {

        if (aChecker.isDefaultCheckerFor(aType, aBCG)) {
			aColl.add(aChecker.getSecurityId());
        } 

		Collection<? extends BoundChecker> theChildrenC = aChecker.getChildCheckers();

        if (theChildrenC != null) {
			for (BoundChecker childChecker : theChildrenC) {
				addBoundCheckers(childChecker, aBCG, aType, aColl, useCache);
            }
        }
    }

    /**
	 * Get the default type strings that bound checkers may be registered for.
	 * 
	 * @param anObject
	 *        The instance object to find checkers for.
	 * @return Type strings that bound checkers applicable for the given object
	 *         may be registered for. The result is ordered according to their
	 *         specificity. The types with lower index are more specific.
	 */
    public List<String> getBoundCheckerDefaultTypes(Object anObject) {
        List<String> checkerTypes = new ArrayList<>();

        String checkerType = getCheckerTypeForInstance(anObject);
        if (checkerType != null) {
        	checkerTypes.add(checkerType);
        }
        
		Object baseType = getObjectType(anObject);
		if (baseType == null) {
			return checkerTypes;
		}
		List<Object> allTypes = CollectionUtil.topsort(new Mapping<Object, Iterable<? extends Object>>() {

			@Override
			public Iterable<? extends Object> map(Object input) {
				return getSuperTypes(input);
			}
		}, Collections.singletonList(baseType), true);

		for (int i = allTypes.size() - 1; i >= 0; i--) {
			checkerType = this.getCheckerTypeForType(allTypes.get(i));
			if (checkerType != null) {
				int size = checkerTypes.size();
				if (size == 0 || (! checkerTypes.get(size - 1).equals(checkerType))) {
					checkerTypes.add(checkerType);
				}
			}
        }

        return checkerTypes;
    }
    
	/**
	 * The type of the most specific checkers that are check access to the given
	 * instance object.
	 * 
	 * @param anObject
	 *        The instance object to find checkers for.
	 * @return The most specific checker type for the given object.
	 * 
	 * @see #getBoundCheckerDefaultTypes(Object) Finding all checker types
	 *      that could check access to the given object.
	 */
    public final String getCheckerType(Object anObject) {
        String instanceCheckerType = getCheckerTypeForInstance(anObject);
        if (instanceCheckerType != null) {
        	return instanceCheckerType;
        } else {
        	return getCheckerTypeForType(getObjectType(anObject));
        }
	}

	/**
	 * Checker type for the concrete object instance.
	 * 
	 * <p>
	 * This object must only be implemented, if the checker cannot be determined
	 * by the given object's {@link #getObjectType(Object) type} alone.
	 * </p>
	 * 
	 * @param anObject
	 *        an object
	 * @return a checker type name
	 * 
	 * @see #getCheckerTypeForType(Object)
	 */
    protected String getCheckerTypeForInstance(Object anObject) {
        return null;
    }

	/**
	 * Checker type for the given object type.
	 * 
	 * <p>
	 * Note: This method is not intended to be overridden outside the framework.
	 * </p>
	 * 
	 * @param type
	 *        The object type representation.
	 * @return a checker type name.
	 */
	protected final String getCheckerTypeForType(Object type) {
		if (type instanceof TLClass) {
			TLClass tlClass = (TLClass) type;
			TLScope scope = tlClass.getScope();
			if (scope instanceof TLModule) {
				return TLModelUtil.qualifiedName(tlClass);
			} else {
				/* Can not use full qualified name for local classes, because it contains id of the
				 * concrete scope element. Better use the checker type of the scope as "scope". */
				return TLModelUtil.qualifiedName(tlClass.getModule().getName(), getCheckerType(scope),
					tlClass.getName());
			}
		} else if (type instanceof MetaObject) {
            return ((MetaObject) type).getName();
        } else if (type instanceof Class<?>) {
            return ((Class<?>) type).getName();
        } else {
        	return null;
        }
	}

	/**
	 * The type abstraction for the given implementation object.
	 * 
	 * <p>
	 * Note: This method is not intended to be overridden outside the framework.
	 * </p>
	 * 
	 * @param anObject
	 *        The object to find its type for.
	 * @return A type for {@link #getCheckerTypeForType(Object)}.
	 */
	protected final Object getObjectType(Object anObject) {
		if (anObject instanceof TLObject) {
			TLStructuredType tType = ((TLObject) anObject).tType();
			if (tType != null) {
				return tType;
			}
			if (((TLObject) anObject).tTransient()) {
				// Transient objects have no table. This actually just occur in tests.
				return anObject.getClass();
			}
			return ((TLObject) anObject).tTable();
		} else if (anObject instanceof Wrapper) {
            return ((Wrapper) anObject).tTable();
        }
        else if (anObject instanceof KnowledgeObject) {
            return ((KnowledgeObject) anObject).tTable();
        }
        else if (anObject != null) {
            return anObject.getClass();
        }
        else {
        	return null;
        }
	}

	/**
	 * The super type of the given type.
	 * 
	 * <p>
	 * Note: This method is not intended to be overridden outside the framework.
	 * </p>
	 * 
	 * @param type
	 *        the type
	 * @return the super type
	 * 
	 * @see #getObjectType(Object) Finding types for implementations.
	 */
	protected final List<?> getSuperTypes(Object type) {
		// Method declared final to prevent introducing even more type abstractions
		// outside the framework.
		if (type instanceof TLClass) {
			return ((TLClass) type).getGeneralizations();
		} else if (type instanceof MOClass) {
			MOClass superclass = ((MOClass) type).getSuperclass();
			return CollectionUtilShared.singletonOrEmptyList(superclass);
        } else if (type instanceof Class<?>) {
			Class<?>[] interfaces = ((Class<?>) type).getInterfaces();
			Class<?> superclass = ((Class<?>) type).getSuperclass();
			if (superclass == null) {
				if (interfaces.length == 0) {
					return Collections.emptyList();
				} else {
					return Arrays.asList(interfaces);
				}
			} else {
				if (interfaces.length == 0) {
					return Collections.singletonList(superclass);
				} else {
					ArrayList<Object> result = new ArrayList<>(interfaces.length + 1);
					result.add(superclass);
					Collections.addAll(result, interfaces);
					return result;
				}
			}
        } else {
			return Collections.emptyList();
        }
    }


    /**
     * Check if the current user may view the given {@link BoundObject}.
     * Use the {@link BoundChecker}s in the checker
     * tree of {@code aChecker} to check it.
     *
     * @param anObject  the {@link BoundObject}
     * @param aChecker  the {@link BoundChecker}
     * @return true if the current user may view the given {@link BoundObject},
     * false otherwise or if the object is <code>null</code>.
     */
	public boolean allowView(TLObject anObject, BoundChecker aChecker) {
		Iterator<BoundChecker> theCheckers = this.getBoundCheckers(anObject, aChecker, null).iterator();

        boolean allow = false;
        while (!allow && theCheckers.hasNext()) {
			BoundChecker theChecker = theCheckers.next();
			allow = ((LayoutComponent) theChecker).supportsModel(anObject) && BoundChecker.allowShowModel(theChecker, anObject);
        }

        return allow;
    }

    /**
     * This method returns a new collection that contains only the allowed bound
     * objects for the current user and the given bound checker. The given
     * collection isn't modified.
     *
     * NOTE!!! This method can only be used if and only if all objects of the
     * given collection have the same type.
     *
     * @param boundObjects
     *            A collection of bound objects with the same type.
     * @param aChecker
     *            A bound checker. Must NOT be <code>null</code>.
     */
    public List allow(Collection boundObjects, BoundChecker aChecker) {
        if (boundObjects == null || boundObjects.size() == 0) {
            return Collections.EMPTY_LIST;
        }

        // Get the bound checkers for the first bound object of the given
        // list. All bound objects in the list must be from the same
        // type!
        BoundObject firstBoundObject = (BoundObject) boundObjects.iterator().next();
        Collection  boundCheckers    = getBoundCheckers(firstBoundObject, aChecker, null);

        // Iterate over all given bound objects and ask the checkers
        // if the bound object is allowed.
        List allowedObjects = new ArrayList(boundObjects.size());
        for (Iterator boundObjectIter = boundObjects.iterator(); boundObjectIter.hasNext();) {
            BoundObject boundObject = (BoundObject) boundObjectIter.next();
            boolean     allowed     = false;

            for (Iterator checkerIter = boundCheckers.iterator(); checkerIter.hasNext();) {
                BoundChecker boundChecker = (BoundChecker) checkerIter.next();
                if (BoundChecker.allowShowSecurityObject(boundChecker, boundObject)) {
                    allowed = true;
                    break;
                }
            }

            if (allowed) {
                allowedObjects.add(boundObject);
            }
        }

        return allowedObjects;
    }

    /**
     * Check if the current user may use the given {@link BoundCommandGroup}
     * on the given {@link BoundObject}. Use the {@link BoundChecker}s in the checker
     * tree of {@code aChecker} to check it.
     *
     * @param anObject  the {@link BoundObject}
     * @param aChecker  the {@link BoundChecker}
     * @param aCmdGrp   the {@link BoundCommandGroup}
     * @return true if the current user may use the given {@link BoundCommandGroup}
     * on the given {@link BoundObject}, false otherwise or if the object is <code>null</code>.
     */
    public boolean allowCommandGroup(BoundObject anObject, BoundChecker aChecker, BoundCommandGroup aCmdGrp) {
		Iterator<BoundChecker> theCheckers =
			getBoundCheckers(anObject, aChecker, aCmdGrp).iterator();

        boolean allow = false;
        while (!allow && theCheckers.hasNext()) {
			allow = BoundChecker.allowCommandOnSecurityObject(theCheckers.next(), aCmdGrp, anObject);
        }

        return allow;
    }

	/**
	 * The {@link BoundCheckerService} singleton.
	 */
	public static BoundCheckerService getInstance() {
		return Module.INSTANCE.getImplementationInstance();
	}

	/**
	 * Singleton reference for the {@link BoundCheckerService}.
	 */
	public static final class Module extends TypedRuntimeModule<BoundCheckerService> {

		/** The singleton instance of this module. */
		public static final Module INSTANCE = new Module();

		private Module() {
			// Singleton constructor.
		}

		@Override
		public Class<BoundCheckerService> getImplementation() {
			return BoundCheckerService.class;
		}
	}

}
