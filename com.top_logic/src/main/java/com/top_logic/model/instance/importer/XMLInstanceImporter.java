/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.instance.importer;

import java.text.ParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import org.apache.commons.codec.binary.Base64;

import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.LogProtocol;
import com.top_logic.basic.LongID;
import com.top_logic.basic.UnreachableAssertion;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.ConfigurationValueProvider;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.XmlDateTimeFormat;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.i18n.log.I18NLog;
import com.top_logic.basic.io.Content;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.binary.BinaryDataURI;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.sql.DBType;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.dob.MOAttribute;
import com.top_logic.dob.meta.MOIndex;
import com.top_logic.dob.meta.MOStructure;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.ModelKind;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLModel;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLPrimitive;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.access.StorageMapping;
import com.top_logic.model.factory.TLFactory;
import com.top_logic.model.fallback.StorageWithFallback;
import com.top_logic.model.instance.exporter.Resolvers;
import com.top_logic.model.instance.exporter.XMLInstanceExporter;
import com.top_logic.model.instance.importer.resolver.InstanceResolver;
import com.top_logic.model.instance.importer.resolver.NoInstanceResolver;
import com.top_logic.model.instance.importer.resolver.ValueResolver;
import com.top_logic.model.instance.importer.schema.AttributeValueConf;
import com.top_logic.model.instance.importer.schema.CustomValueConf;
import com.top_logic.model.instance.importer.schema.GlobalRefConf;
import com.top_logic.model.instance.importer.schema.InstanceRefConf;
import com.top_logic.model.instance.importer.schema.ModelRefConf;
import com.top_logic.model.instance.importer.schema.ObjectConf;
import com.top_logic.model.instance.importer.schema.ObjectsConf;
import com.top_logic.model.instance.importer.schema.ObjectsConf.ResolverDef;
import com.top_logic.model.instance.importer.schema.PrimitiveValueConf;
import com.top_logic.model.instance.importer.schema.ValueConf;
import com.top_logic.model.instance.importer.schema.ValueVisitor;
import com.top_logic.model.util.TLModelUtil;

/**
 * Object instance importer instantiating interconnected objects based on a XML configuration.
 * 
 * @see ObjectsConf
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class XMLInstanceImporter implements ValueVisitor<Object, TLStructuredTypePart> {

	private final TLFactory _factory;

	private final TLModel _model;

	private I18NLog _log =
		new LogProtocol(XMLInstanceImporter.class).asI18NLog(ResourcesModule.getInstance().getLogBundle());

	private Map<String, TLObject> _objectById = new HashMap<>();

	/**
	 * Descriptions within the {@link #skipContent(ExistingObject) skipped content} of existing
	 * objects, indexed by their {@link ObjectConf#getId() local ID}.
	 * 
	 * @see #findSkipped(InstanceRefConf, TLStructuredTypePart)
	 */
	private final Map<String, ExistingObject> _skippedObjects = new HashMap<>();

	/**
	 * {@link GlobalRefConf}s within the {@link #skipContent(ExistingObject) skipped content} of
	 * existing objects, indexed by their {@link GlobalRefConf#getLocalId() local ID}.
	 * 
	 * @see #findSkipped(InstanceRefConf, TLStructuredTypePart)
	 */
	private final Map<String, GlobalRefConf> _skippedGlobalRefs = new HashMap<>();

	/**
	 * The places of all objects that this import has resolved as element of a composite reference.
	 * 
	 * <p>
	 * The value of the reference may not be stored yet, if it contains a forwards reference. For an
	 * object that was resolved through a reference, its container before is included.
	 * </p>
	 * 
	 * @see #checkContainers()
	 */
	private final Map<TLObject, List<PartLocation>> _locationsByPart = new LinkedHashMap<>();

	/**
	 * @see #checkUniqueKeys()
	 */
	private final List<AdditionalPart> _additionalParts = new ArrayList<>();

	private Resolvers _resolvers = new Resolvers(_log);

	private InstanceResolver _defaultResolver = NoInstanceResolver.INSTANCE;

	/**
	 * Actions for resolving forwards references in the import.
	 * 
	 * <p>
	 * A forwards references is the usage of an import-local object ID in a value before the object
	 * that is identified by this ID has been imported.
	 * </p>
	 */
	private List<Runnable> _delayed = new ArrayList<>();

	private Object _context;

	/**
	 * The attribute whose value is currently resolved, <code>null</code> while resolving top-level
	 * objects.
	 * 
	 * @see #createObject(ObjectConf)
	 */
	private Storage _storage;

	/**
	 * @see #isUpdateExisting()
	 */
	private boolean _updateExisting;

	/**
	 * Objects that an update has removed from a composition of their owner.
	 * 
	 * @see #deleteRemovedChildren()
	 */
	private final Set<TLObject> _removedChildren = new LinkedHashSet<>();

	/**
	 * Creates a {@link XMLInstanceImporter}.
	 *
	 * @param model
	 *        See {@link #getModel()}.
	 * @param factory
	 *        See {@link #getFactory()}.
	 */
	public XMLInstanceImporter(TLModel model, TLFactory factory) {
		_model = model;
		_factory = factory;
	}

	/**
	 * Arbitrary context object that can be used from {@link InstanceResolver}s to find an object by
	 * a local ID.
	 */
	public Object getContext() {
		return _context;
	}

	/**
	 * @see #getContext()
	 */
	public void setContext(Object context) {
		_context = context;
	}

	/**
	 * The model based on which the import configuration is based on.
	 */
	public TLModel getModel() {
		return _model;
	}

	/**
	 * The {@link TLFactory} that is responsible for creating objects to import.
	 */
	public TLFactory getFactory() {
		return _factory;
	}

	/**
	 * The {@link InstanceResolver} to resolve {@link GlobalRefConf}s of the given kind.
	 * 
	 * @param kind
	 *        The type kind to register the given resolver for. See
	 *        {@link InstanceResolver#resolve(I18NLog, Object, String, String)}.
	 * 
	 * @see #addResolver(String, InstanceResolver)
	 */
	public InstanceResolver getResolver(String kind) {
		return resolver(kind);
	}

	/**
	 * @see #getResolver(String)
	 */
	public void addResolver(String kind, InstanceResolver resolver) {
		_resolvers.put(kind, resolver);
	}

	/**
	 * {@link InstanceResolver} for all kinds for which no special resolver has been registered.
	 * 
	 * @see #addResolver(String, InstanceResolver)
	 */
	public InstanceResolver getDefaultResolver() {
		return _defaultResolver;
	}

	/**
	 * @see #getDefaultResolver()
	 */
	public void setDefaultResolver(InstanceResolver defaultResolver) {
		_defaultResolver = defaultResolver;
	}

	/**
	 * Whether objects that already exist in the target system are updated with the values of the
	 * import description.
	 * 
	 * <p>
	 * By default, an object whose {@link ObjectConf#getGlobalId() global ID} can be resolved is used
	 * as it is, the {@link ObjectConf#getAttributes() attribute values} of its description are not
	 * stored.
	 * </p>
	 * 
	 * <p>
	 * An object described within a composition reference of a newly created owner is an exception: An
	 * existing object that is already part of another object stays there, and a new part is created.
	 * The same holds for an object that the import has already added to another object.
	 * </p>
	 * 
	 * <p>
	 * With and without update, an {@link InstanceRefConf} or {@link GlobalRefConf} within a
	 * composition reference adds exactly the referenced object. An error is reported, if this object
	 * is still part of another composition reference after all values are stored.
	 * </p>
	 * 
	 * <p>
	 * An {@link InstanceRefConf} to an object described within the attribute values of an existing
	 * object leads to the corresponding existing object: An object described within a composition
	 * reference is searched among the objects its existing owner currently has in this reference, in
	 * the same way as when updating (see below). All other objects are resolved by their global ID. If
	 * there is no such object, or it is not unique, an error is reported for the reference.
	 * Descriptions that are not referenced are not resolved.
	 * </p>
	 * 
	 * <p>
	 * When updating, the attribute values of the description are stored to the existing object. An
	 * attribute that is described without value is cleared, an attribute that is not described at all
	 * keeps its value. An object referenced by a {@link GlobalRefConf} is not modified.
	 * </p>
	 * 
	 * <p>
	 * An object described within a composition reference is searched only among the objects its owner
	 * currently has in this reference: It is the one of the same type for which the
	 * {@link InstanceResolver} of that type {@link InstanceResolver#buildId(TLObject) builds} the
	 * global ID of the description. The global ID of such an object therefore must be unique only
	 * within its owner. If no such object exists, or the type has no resolver, a new object is created.
	 * </p>
	 * 
	 * <p>
	 * A global ID that occurs more than once in the same composition reference of an owner, either
	 * among the existing objects or among the descriptions, matches nothing: A warning is logged, all
	 * described objects with this global ID are created, and the existing ones are removed.
	 * </p>
	 * 
	 * <p>
	 * At the end of the import, all objects are deleted that were removed from a composition reference
	 * and not added to another one. Top-level objects are never deleted.
	 * </p>
	 * 
	 * <p>
	 * If the import reports errors to the {@link #getLog() log}, its transaction must not be
	 * committed: an object that could not be imported is missing in the composition of its owner.
	 * </p>
	 */
	public boolean isUpdateExisting() {
		return _updateExisting;
	}

	/**
	 * @see #isUpdateExisting()
	 */
	public void setUpdateExisting(boolean updateExisting) {
		_updateExisting = updateExisting;
	}

	/**
	 * The object that was imported for the given configured ID.
	 * 
	 * @param id
	 *        The ID the import data was associated with. See {@link ObjectConf#getId()}.
	 * @return The imported object.
	 * 
	 * @see #getAllImportedObjects()
	 */
	@SuppressWarnings("unchecked")
	public <T extends TLObject> T getObject(String id) {
		return (T) _objectById.get(id);
	}

	/**
	 * All objects that have been imported in the call to {@link #importInstances(ObjectsConf)}.
	 * 
	 * @see #getObject(String)
	 */
	public Collection<TLObject> getAllImportedObjects() {
		return _objectById.values();
	}

	/**
	 * The {@link I18NLog} that is used for reporting errors in the import process.
	 * 
	 * @see #setLog(I18NLog)
	 */
	public I18NLog getLog() {
		return _log;
	}

	/**
	 * @see #getLog()
	 */
	public void setLog(I18NLog log) {
		_log = log;
		_resolvers.setLog(log);
	}

	/**
	 * Starts the import of the given import description.
	 * 
	 * @param objects
	 *        The description of the objects to import.
	 * @return The top-level objects that were present in the given configuration, see
	 *         {@link #importInstances(List)}.
	 */
	public List<TLObject> importInstances(ObjectsConf objects) {
		for (ResolverDef def : objects.getResolvers().values()) {
			InstanceResolver resolver = TypedConfigUtil.createInstance(def.getImpl());
			addResolver(def.getType().qualifiedName(), resolver);
		}

		List<ValueConf> configs = objects.getObjects();
		return importInstances(configs);
	}

	/**
	 * Instantiates all given configurations.
	 * 
	 * @return The objects imported from the given configurations. An entry is <code>null</code>, if
	 *         its object could not be imported or its reference is unknown, which is reported as
	 *         error. It is also <code>null</code>, without an error, if it refers to a part that an
	 *         existing object does not have.
	 */
	public List<TLObject> importInstances(List<? extends ValueConf> configs) {
		List<TLObject> result = new ArrayList<>();
		Map<Integer, InstanceRefConf> forwards = new LinkedHashMap<>();
		for (ValueConf config : configs) {
			TLObject obj;
			try {
				obj = (TLObject) config.visit(this, null);
			} catch (UnresolvedRef ex) {
				// Retried below.
				obj = null;
				forwards.put(Integer.valueOf(result.size()), ex.getRef());
			}
			result.add(obj);
		}

		for (Runnable delayed : _delayed) {
			delayed.run();
		}
		_delayed.clear();

		for (Entry<Integer, InstanceRefConf> forward : forwards.entrySet()) {
			InstanceRefConf ref = forward.getValue();
			try {
				result.set(forward.getKey().intValue(), visit(ref, null));
			} catch (UnresolvedRef ex) {
				if (!isSkipped(ref)) {
					reportUnresolved(ref);
				}
			}
		}

		checkUniqueKeys();
		if (checkContainers()) {
			deleteRemovedChildren();
		} else {
			// The import has failed, the container of an object is not well-defined.
			_removedChildren.clear();
		}
		_locationsByPart.clear();

		return result;
	}

	/**
	 * Whether the given reference leads to the content of an existing object that is not updated.
	 */
	private boolean isSkipped(InstanceRefConf ref) {
		return _skippedObjects.containsKey(ref.getId()) || _skippedGlobalRefs.containsKey(ref.getId());
	}

	/**
	 * Reports parts that were created although the database does not allow a second object with the
	 * same key.
	 * 
	 * <p>
	 * Without this check, committing the import would fail with a database error that does not name
	 * the object.
	 * </p>
	 */
	private void checkUniqueKeys() {
		for (AdditionalPart part : _additionalParts) {
			TLObject existing = part.existing();
			if (!hasSameUniqueKey(part.created(), existing)) {
				continue;
			}
			TLObject container = existing.tContainer();
			if (container == null) {
				container = _locationsByPart.get(existing).get(0).owner();
			}
			ObjectConf config = part.config();
			_log.error(I18NConstants.KEY_OF_PART_NOT_UNIQUE__TYPE_ID_LOC_OWNER.fill(config.getType(),
				config.getGlobalId(), config.location(), MetaLabelProvider.INSTANCE.getLabel(container)));
		}
		_additionalParts.clear();
	}

	/**
	 * Reports references in compositions that would add an object to a second container.
	 * 
	 * <p>
	 * This is checked after all values are stored: only then it is decided, whether an object was
	 * removed from its previous container. A container that the import deletes counts, too: its parts
	 * are deleted with it.
	 * </p>
	 * 
	 * @return Whether all objects have at most one container.
	 */
	private boolean checkContainers() {
		boolean ok = true;
		for (Entry<TLObject, List<PartLocation>> entry : _locationsByPart.entrySet()) {
			if (entry.getValue().size() == 1) {
				continue;
			}
			TLObject part = entry.getKey();
			List<PartLocation> locations =
				entry.getValue().stream().filter(location -> location.contains(part)).toList();
			if (locations.size() <= 1) {
				continue;
			}

			ok = false;
			// The object belongs to the place where it was before, or where it is described.
			PartLocation current =
				locations.stream().filter(l -> l.ref() == null).findFirst().orElse(locations.get(0));
			for (PartLocation location : locations) {
				if (location != current && location.ref() != null) {
					_log.error(I18NConstants.PART_HAS_OTHER_CONTAINER__OBJ_TYPE_LOC_OWNER_CURRENT.fill(
						MetaLabelProvider.INSTANCE.getLabel(part), TLModelUtil.qualifiedName(part.tType()),
						location.ref().location(), MetaLabelProvider.INSTANCE.getLabel(location.owner()),
						MetaLabelProvider.INSTANCE.getLabel(current.owner())));
				}
			}
		}
		return ok;
	}

	/**
	 * Remembers that the given object is an element of the given composite reference.
	 * 
	 * @param config
	 *        The description of the element.
	 */
	private void addLocation(TLObject part, Storage storage, ValueConf config) {
		List<PartLocation> locations = _locationsByPart.computeIfAbsent(part, x -> new ArrayList<>());
		if (config instanceof ObjectConf) {
			addLocation(locations, new PartLocation(storage.getOwner(), storage.getPart().getName(), null));
			return;
		}

		if (locations.isEmpty()) {
			TLReference reference = part.tContainerReference();
			if (reference != null) {
				locations.add(new PartLocation(part.tContainer(), reference.getName(), null));
			}
		}
		addLocation(locations, new PartLocation(storage.getOwner(), storage.getPart().getName(), config));
	}

	private static void addLocation(List<PartLocation> locations, PartLocation location) {
		if (locations.stream().noneMatch(location::isSamePlace)) {
			locations.add(location);
		}
	}

	private static boolean hasSameUniqueKey(TLObject created, TLObject existing) {
		if (created.tTransient() || existing.tTransient()) {
			return false;
		}
		MOStructure table = created.tTable();
		if (!table.equals(existing.tTable())) {
			return false;
		}
		for (MOIndex index : table.getIndexes()) {
			if (index.isUnique() && index != table.getPrimaryKey() && hasSameKey(index, created, existing)) {
				return true;
			}
		}
		return false;
	}

	private static boolean hasSameKey(MOIndex index, TLObject created, TLObject existing) {
		for (MOAttribute attribute : index.getAttributes()) {
			if (attribute.isSystem()) {
				// Branch and revision are the same for all current objects.
				continue;
			}
			Object value = created.tGetData(attribute.getName());
			if (value == null || !value.equals(existing.tGetData(attribute.getName()))) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Deletes the objects that were removed from the composition of their owner.
	 * 
	 * <p>
	 * This must happen after all values are assigned: only then it is decided, whether an object was
	 * moved to another container, and no assignment accesses a deleted object.
	 * </p>
	 */
	private void deleteRemovedChildren() {
		KBUtils.deleteAll(_removedChildren.iterator(), child -> child.tContainer() == null);
		_removedChildren.clear();
	}

	/**
	 * Creates the object described by the given configuration.
	 * 
	 * <p>
	 * An object that is the value of a composite reference of its owner is created with the owner
	 * as creation context, see {@link TLFactory#createObject(TLClass, TLObject)}. This is the same
	 * context an object created in the UI or via TL-Script within its container receives, so that
	 * defaults computed from the creation context (e.g. sequence numbers per container) are
	 * computed the same way for imported objects. A top-level object is created without context.
	 * </p>
	 * 
	 * @param config
	 *        The description of the object to create.
	 */
	private TLObject createObject(ObjectConf config) {
		TLClass type = (TLClass) TLModelUtil.findType(_model, config.getType());
		return _factory.createObject(type, inComposition() ? _storage.getOwner() : null);
	}

	/**
	 * Whether the currently resolved object becomes the value of a composite reference.
	 */
	private boolean inComposition() {
		return _storage != null && _storage.isComposite();
	}

	/**
	 * Stores the values of the given description to the given object.
	 *
	 * <p>
	 * The value of an attribute with fallback is not stored, if the description also contains its
	 * storage attribute: it may be inherited, see
	 * {@link StorageWithFallback#isStorageDescribed(TLStructuredType, TLStructuredTypePart, Predicate)}.
	 * </p>
	 */
	private TLObject importObject(ObjectConf config, TLObject obj) {
		addObject(config.getId(), obj);
		TLClass type = (TLClass) obj.tType();
		Set<String> described =
			config.getAttributes().stream().map(AttributeValueConf::getName).collect(Collectors.toSet());
		for (AttributeValueConf valueConf : config.getAttributes()) {
			String attrName = valueConf.getName();
			TLStructuredTypePart part = type.getPart(attrName);
			if (part == null) {
				_log.error(I18NConstants.NO_SUCH_PART__ATTR_TYPE_LOC.fill(attrName, type, valueConf.location()));
				continue;
			}
			if (StorageWithFallback.isStorageDescribed(type, part, described::contains)) {
				continue;
			}

			try {
				loadValue(new Storage(obj, part, valueConf), valueConf);
			} catch (Exception ex) {
				_log.error(I18NConstants.FAILED_TO_RESOLVE_VALUE__VAL_LOC_MSG.fill(valueConf.getValue(),
					valueConf.location(), ExceptionUtil.reasonKey(ex)), ex);
				continue;
			}
		}
		return obj;
	}

	private static Collection<?> asCollection(Object value) {
		if (value instanceof Collection<?> coll) {
			return coll;
		} else if (value == null) {
			return Collections.emptyList();
		} else {
			return Collections.singletonList(value);
		}
	}

	private void loadValue(Storage storage, AttributeValueConf valueConf) {
		if (storage.getPart().getModelKind() == ModelKind.REFERENCE) {
			if (valueConf.getValue() != null) {
				_log.error(I18NConstants.CANNOT_ASSIGN_PLAIN_VALUE_TO_REF__ATTR_VAL_LOC.fill(
					storage.getPart(), valueConf.getValue(), valueConf.location()));
			}
			loadCollectionValue(storage, valueConf);
		} else {
			if (valueConf.getCollectionValue().size() > 0) {
				loadCollectionValue(storage, valueConf);
			} else {
				storage.set(parse(_log, (TLPrimitive) storage.getPart().getType(), valueConf.getValue()));
			}
		}
	}

	private void loadCollectionValue(Storage storage, AttributeValueConf valueConf) {
		loadCollectionValue(storage, valueConf.getCollectionValue());
	}

	private void loadCollectionValue(Storage storage, List<? extends ValueConf> references) {
		if (references.isEmpty()) {
			storage.set(Collections.emptyList());
		}
		else if (references.size() == 1) {
			ValueConf valueConf = references.get(0);

			try {
				loadSingle(storage, valueConf);
			} catch (UnresolvedRef ex) {
				_delayed.add(() -> {
					try {
						loadSingle(storage, valueConf);
					} catch (UnresolvedRef ex2) {
						reportUnresolved(ex2.getRef());
					}
				});
			}
		}
		else {
			try {
				loadCollection(storage, references);
			} catch (UnresolvedRef ex) {
				_delayed.add(() -> {
					try {
						loadCollection(storage, references);
					} catch (UnresolvedRef ex2) {
						reportUnresolved(ex2.getRef());
					}
				});
			}
		}
	}

	private void reportUnresolved(InstanceRefConf ref) {
		ExistingObject skipped = _skippedObjects.get(ref.getId());
		if (skipped == null) {
			GlobalRefConf globalRef = _skippedGlobalRefs.get(ref.getId());
			if (globalRef != null) {
				_log.error(
					I18NConstants.FAILED_TO_RESOLVE_OBJECT__TYPE_ID.fill(globalRef.getKind(), globalRef.getId()));
			} else {
				_log.error(I18NConstants.UNRESOLVED_REFERENCE__ID_LOC.fill(ref.getId(), ref.location()));
			}
			return;
		}

		ObjectConf config = skipped.getConfig();
		if (config.getGlobalId() == null) {
			_log.error(I18NConstants.NO_COUNTERPART_IN_EXISTING_OBJECT__REF_LOC_TYPE_OBJLOC.fill(
				ref.getId(), ref.location(), config.getType(), config.location()));
		} else {
			_log.error(I18NConstants.NO_COUNTERPART_IN_EXISTING_OBJECT__REF_LOC_TYPE_ID_OBJLOC.fill(
				ref.getId(), ref.location(), config.getType(), config.getGlobalId(), config.location()));
		}
	}

	private void loadSingle(Storage storage, ValueConf valueConf) throws UnresolvedRef {
		storage.set(resolveSingle(storage, valueConf));
	}

	private void loadCollection(Storage storage, List<? extends ValueConf> references) throws UnresolvedRef {
		ArrayList<Object> result = new ArrayList<>(references.size());
		UnresolvedRef unresolved = null;
		for (ValueConf ref : references) {
			try {
				Object element = resolveSingle(storage, ref);
				if (element != null) {
					result.add(element);
				}
			} catch (UnresolvedRef ex) {
				// Import the remaining elements nevertheless, they may be referenced from elsewhere.
				if (unresolved == null) {
					unresolved = ex;
				}
			}
		}
		if (unresolved != null) {
			throw unresolved;
		}
		storage.set(result);
	}

	/**
	 * Resolves the given element of the value of the given attribute.
	 * 
	 * <p>
	 * An element is resolved only once, even if loading the value is repeated because another element
	 * is a forwards reference. Otherwise, the repetition would create the described objects again.
	 * </p>
	 */
	private Object resolveSingle(Storage storage, ValueConf ref) throws UnresolvedRef {
		Map<ValueConf, Object> resolved = storage.getResolved();
		if (resolved.containsKey(ref)) {
			return resolved.get(ref);
		}

		Storage before = _storage;
		_storage = storage;
		try {
			Object result = ref.visit(this, storage.getPart());
			resolved.put(ref, result);
			if (storage.isComposite() && result instanceof TLObject part) {
				addLocation(part, storage, ref);
			}
			return result;
		} finally {
			_storage = before;
		}
	}

	@Override
	public Object visit(PrimitiveValueConf ref, TLStructuredTypePart attribute) {
		String value = ref.getValue();
		return parse(_log, (TLPrimitive) attribute.getType(), value);
	}

	@Override
	public Object visit(CustomValueConf ref, TLStructuredTypePart arg) {
		ValueResolver resolver = _resolvers.valueResolver(arg);
		return resolver.resolve(arg, ref);
	}

	@Override
	public TLObject visit(InstanceRefConf ref, TLStructuredTypePart arg) throws UnresolvedRef {
		TLObject result = _objectById.get(ref.getId());
		if (result == null) {
			return findSkipped(ref, arg);
		}
		return result;
	}

	/**
	 * Resolves a reference to an object that is described within the content of an existing object
	 * that is not updated.
	 * 
	 * @param attribute
	 *        The attribute whose value contains the reference, <code>null</code> for a top-level
	 *        reference.
	 * @return The existing object, or <code>null</code>, if looking it up has reported an error.
	 * @throws UnresolvedRef
	 *         If there is no such description, or (currently) no corresponding object.
	 */
	private TLObject findSkipped(InstanceRefConf ref, TLStructuredTypePart attribute) throws UnresolvedRef {
		String id = ref.getId();
		ExistingObject skipped = _skippedObjects.get(id);
		GlobalRefConf globalRef = _skippedGlobalRefs.get(id);

		TLObject result = null;
		try {
			if (skipped != null) {
				result = skipped.resolve();
			} else if (globalRef != null) {
				result = resolver(globalRef.getKind()).resolve(_log, _context, globalRef.getKind(), globalRef.getId());
			}
		} catch (Exception ex) {
			if (attribute == null) {
				// A top-level reference only adds an object to the result, it may be missing there.
				throw new UnresolvedRef(ref);
			}
			String kind = skipped != null ? skipped.getConfig().getType() : globalRef.getKind();
			String globalId = skipped != null ? skipped.getConfig().getGlobalId() : globalRef.getId();
			_log.error(
				I18NConstants.FAILED_TO_RESOLVE_OBJECT__TYPE_ID_MSG.fill(kind, globalId, ExceptionUtil.reasonKey(ex)),
				ex);
			return null;
		}
		if (result == null) {
			throw new UnresolvedRef(ref);
		}
		addObject(id, result);
		return result;
	}

	@Override
	public Object visit(ObjectConf ref, TLStructuredTypePart arg) {
		try {
			TLObject existing = findExisting(ref);
			if (existing == null) {
				return importObject(ref, createObject(ref));
			}
			if (_updateExisting) {
				return importObject(ref, existing);
			}
			if (inComposition() && isPartOfOther(existing)) {
				TLObject created = createObject(ref);
				_additionalParts.add(new AdditionalPart(ref, created, existing));
				return importObject(ref, created);
			}
			addObject(ref.getId(), existing);
			skipContent(new ExistingObject(ref, existing));
			return existing;
		} catch (Exception ex) {
			_log.error(I18NConstants.FAILED_TO_IMPORT__ID_TYPE_MSG.fill(ref.getId(), ref.getType(), ExceptionUtil.reasonKey(ex)), ex);
			return null;
		}
	}

	/**
	 * Whether the given object must not become the value of the currently resolved composite
	 * reference, because it would be taken away from its container.
	 */
	private boolean isPartOfOther(TLObject existing) {
		if (_locationsByPart.containsKey(existing)) {
			return true;
		}
		TLObject container = existing.tContainer();
		return container != null && container != _storage.getOwner();
	}

	/**
	 * Remembers all descriptions in the content of the given object that can be referenced from
	 * elsewhere, without resolving them.
	 * 
	 * @see #findSkipped(InstanceRefConf, TLStructuredTypePart)
	 */
	private void skipContent(ExistingObject owner) {
		for (AttributeValueConf valueConf : owner.getConfig().getAttributes()) {
			for (ValueConf element : valueConf.getCollectionValue()) {
				if (element instanceof ObjectConf config) {
					ExistingObject inner = new ExistingObject(config, owner, valueConf);
					if (config.getId() != null) {
						_skippedObjects.put(config.getId(), inner);
					}
					skipContent(inner);
				} else if (element instanceof GlobalRefConf globalRef && globalRef.getLocalId() != null) {
					_skippedGlobalRefs.put(globalRef.getLocalId(), globalRef);
				}
			}
		}
	}

	/**
	 * Looks up the object in the target system that is described by the given configuration.
	 * 
	 * @return The existing object, or <code>null</code>, if a new one must be created.
	 */
	private TLObject findExisting(ObjectConf ref) {
		if (_updateExisting && inComposition()) {
			return _storage.findChild(ref);
		}

		String globalId = ref.getGlobalId();
		if (globalId == null) {
			return null;
		}
		String kind = ref.getType();
		return resolver(kind).resolve(_log, _context, kind, globalId);
	}

	/**
	 * Associates the descriptions in the value of a composite reference with the objects that are
	 * currently stored there, see {@link #isUpdateExisting()}.
	 * 
	 * @param owner
	 *        The object whose composite reference is imported.
	 * @param part
	 *        The composite reference.
	 * @param valueConf
	 *        The description of the value to import.
	 * @param ambiguous
	 *        Receives each key that is not unique, either among the existing objects or among the
	 *        descriptions. Such a key matches nothing.
	 * @return The existing object for each description that has one.
	 */
	private Map<ObjectConf, TLObject> matchChildren(TLObject owner, TLStructuredTypePart part,
			AttributeValueConf valueConf, Consumer<ChildKey> ambiguous) {
		Map<ChildKey, List<ObjectConf>> configsByKey = new HashMap<>();
		Set<String> kinds = new HashSet<>();
		for (ValueConf element : valueConf.getCollectionValue()) {
			if (element instanceof ObjectConf config && config.getGlobalId() != null) {
				ChildKey key = new ChildKey(config.getType(), config.getGlobalId());
				configsByKey.computeIfAbsent(key, x -> new ArrayList<>()).add(config);
				kinds.add(config.getType());
			}
		}

		Map<ChildKey, List<TLObject>> childrenByKey = new LinkedHashMap<>();
		for (Object element : asCollection(owner.tValue(part))) {
			TLObject child = (TLObject) element;
			String kind = TLModelUtil.qualifiedName(child.tType());
			if (!kinds.contains(kind)) {
				continue;
			}
			InstanceResolver resolver = resolver(kind);
			if (resolver == NoInstanceResolver.INSTANCE) {
				continue;
			}
			ChildKey key = new ChildKey(kind, resolver.buildId(child));
			childrenByKey.computeIfAbsent(key, x -> new ArrayList<>()).add(child);
		}

		Map<ObjectConf, TLObject> result = new IdentityHashMap<>();
		for (Entry<ChildKey, List<TLObject>> entry : childrenByKey.entrySet()) {
			ChildKey key = entry.getKey();
			List<ObjectConf> configs = configsByKey.get(key);
			if (configs == null) {
				continue;
			}
			List<TLObject> candidates = entry.getValue();
			if (configs.size() > 1 || candidates.size() > 1) {
				// Do not choose an arbitrary object.
				ambiguous.accept(key);
				continue;
			}
			result.put(configs.get(0), candidates.get(0));
		}
		return result;
	}

	@Override
	public TLObject visit(GlobalRefConf ref, TLStructuredTypePart arg) {
		try {
			String kind = ref.getKind();
			TLObject result = resolver(kind).resolve(_log, _context, kind, ref.getId());
			if (result == null) {
				_log.error(
					I18NConstants.FAILED_TO_RESOLVE_OBJECT__TYPE_ID.fill(ref.getKind(), ref.getId()));
			} else {
				String localId = ref.getLocalId();
				if (localId != null) {
					// Remember for later use without resolving the global reference again.
					addObject(localId, result);
				}
			}
			return result;
		} catch (Exception ex) {
			_log.error(
				I18NConstants.FAILED_TO_RESOLVE_OBJECT__TYPE_ID_MSG.fill(ref.getKind(), ref.getId(), ExceptionUtil.reasonKey(ex)),
				ex);
			return null;
		}
	}

	private InstanceResolver resolver(String kind) {
		InstanceResolver resolver = _resolvers.get(kind);
		if (resolver == null) {
			resolver = _defaultResolver;
		}
		return resolver;
	}

	@Override
	public TLObject visit(ModelRefConf ref, TLStructuredTypePart arg) {
		String name = ref.getName();
		int typeStart = name.indexOf(':');
		int partStart = name.indexOf('#');

		if (typeStart >= 0) {
			String moduleName = name.substring(0, typeStart);
			TLModule module = resolveModule(ref, moduleName);
			if (module == null) {
				return null;
			}
			if (partStart >= 0) {
				String typeName = name.substring(typeStart + 1, partStart);
				TLType type = resolveType(ref, module, typeName);
				if (type == null) {
					return null;
				}

				String partName = name.substring(partStart + 1);

				switch (type.getModelKind()) {
					case DATATYPE: {
						_log.error(I18NConstants.PRIMITIVE_TYPE_WITH_PART__TYPE_PART_LOC.fill(typeName, partName,
							ref.location()));
						return null;
					}
					case ENUMERATION: {
						TLClassifier part = resolveClassifier((TLEnumeration) type, partName);
						if (part == null) {
							_log.error(I18NConstants.NO_SUCH_CLASSIFIER__TYPE_PART_LOC.fill(typeName, partName,
								ref.location()));
							return null;
						}
						return part;
					}
					case ASSOCIATION:
					case CLASS: {
						TLStructuredTypePart part = ((TLStructuredType) type).getPart(partName);
						if (part == null) {
							_log.error(
								I18NConstants.NO_SUCH_PART__TYPE_PART_LOC.fill(typeName, partName, ref.location()));
							return null;
						}
						return part;
					}

					default:
						_log.error(I18NConstants.UNKNOWN_TYPE__KIND_TYPE_LOC.fill(type.getModelKind(), typeName,
							ref.location()));
						return null;
				}


			} else {
				String typeName = name.substring(typeStart + 1);
				return resolveType(ref, module, typeName);
			}
		} else {
			if (partStart >= 0) {
				String moduleName = name.substring(0, partStart);

				TLModule module = resolveModule(ref, moduleName);
				if (module == null) {
					return null;
				}

				String partName = name.substring(partStart + 1);
				TLObject singleton = module.getSingleton(partName);
				if (singleton == null) {
					_log.error(
						I18NConstants.NO_SUCH_SINGLETON__NAME_MODULE_LOC.fill(partName, moduleName, ref.location()));
				}
				return singleton;
			} else {
				String moduleName = name;

				TLModule module = resolveModule(ref, moduleName);
				if (module == null) {
					return null;
				}

				return module;
			}
		}
	}

	private TLClassifier resolveClassifier(TLEnumeration type, String partName) {
		for (TLClassifier classifier : type.getClassifiers()) {
			if (classifier.getName().equals(partName)) {
				return classifier;
			}
		}
		return null;
	}

	private TLModule resolveModule(ModelRefConf ref, String moduleName) {
		TLModule module = _model.getModule(moduleName);
		if (module == null) {
			_log.error(I18NConstants.NO_SUCH_MODULE__NAME_REF_LOC.fill(moduleName, ref.getName(), ref.location()));
			return null;
		}
		return module;
	}

	private TLType resolveType(ModelRefConf ref, TLModule module, String typeName) {
		TLType type = module.getType(typeName);
		if (type == null) {
			_log.error(I18NConstants.NO_SUCH_TYPE__NAME_REF_LOC.fill(typeName, ref.getName(), ref.location()));
			return null;
		}
		return type;
	}

	/**
	 * Parses a primitive type value given in its plain textual form.
	 *
	 * <p>
	 * If the application type of the given type's {@link StorageMapping} declares a {@link Format},
	 * the value is read with that format. Otherwise, the value is the serialized form of the value
	 * stored in the database and is converted to a business object by the {@link StorageMapping} of
	 * the given type.
	 * </p>
	 *
	 * <p>
	 * A binary value is either a data URI keeping content type and file name, see
	 * {@link BinaryDataURI#decode(String)}, or a bare base64 string, which is read as
	 * {@link BinaryData} with content type {@link BinaryData#CONTENT_TYPE_OCTET_STREAM} and no name.
	 * </p>
	 *
	 * @return The parsed value, or <code>null</code>, if the value cannot be parsed. A parse
	 *         failure is reported to the given log.
	 *
	 * @see XMLInstanceExporter#serialize(TLPrimitive, Object)
	 */
	public static Object parse(I18NLog log, TLPrimitive type, String value) {
		if (value == null || value.trim().isEmpty()) {
			return null;
		}
		try {
			ConfigurationValueProvider<?> format = Resolvers.format(type);
			if (format != null) {
				return format.getValue(AttributeValueConf.VALUE, value);
			}
		} catch (ConfigurationException ex) {
			log.error(I18NConstants.INVALID_VALUE_FORMAT__VAL_TYPE_MSG
				.fill(value, TLModelUtil.qualifiedName(type), ExceptionUtil.reasonKey(ex)), ex);
			return null;
		}
		return type.getStorageMapping().getBusinessObject(parseStorageValue(log, type.getDBType(), value));
	}

	private static Object parseStorageValue(I18NLog log, DBType dbType, String value) {
		switch (dbType) {
			case BLOB: {
				try {
					if (BinaryDataURI.isDataURI(value)) {
						return BinaryDataURI.decode(value);
					}
					byte[] result = Base64.decodeBase64(value);
					return BinaryDataFactory.createBinaryData(result);
				} catch (Exception ex) {
					String prefix =
						value.substring(0, Math.min(20, value.length())) + (value.length() > 40 ? "..." : "");
					log.error(I18NConstants.INVALID_BINARY_FORMAT__VAL_MSG.fill(prefix, ExceptionUtil.reasonKey(ex)), ex);
					return null;
				}
			}
			case BOOLEAN:
				return Boolean.valueOf(value);
			case DATE:
			case TIME:
			case DATETIME:
				try {
					return XmlDateTimeFormat.INSTANCE.parseObject(value);
				} catch (ParseException ex) {
					log.error(I18NConstants.INVALID_DATE_FORMAT__VAL_MSG.fill(value, ExceptionUtil.reasonKey(ex)), ex);
					return null;
				}
			case DECIMAL:
			case DOUBLE:
				try {
					return Double.parseDouble(value);
				} catch (NumberFormatException ex) {
					log.error(I18NConstants.INVALID_NUMBER_FORMAT__VAL_MSG.fill(value, ExceptionUtil.reasonKey(ex)), ex);
					return null;
				}
			case FLOAT:
				try {
					return Float.parseFloat(value);
				} catch (NumberFormatException ex) {
					log.error(I18NConstants.INVALID_NUMBER_FORMAT__VAL_MSG.fill(value, ExceptionUtil.reasonKey(ex)), ex);
					return null;
				}
			case BYTE:
				try {
					return Byte.parseByte(value);
				} catch (NumberFormatException ex) {
					log.error(I18NConstants.INVALID_NUMBER_FORMAT__VAL_MSG.fill(value, ExceptionUtil.reasonKey(ex)), ex);
					return null;
				}
			case SHORT:
				try {
					return Short.parseShort(value);
				} catch (NumberFormatException ex) {
					log.error(I18NConstants.INVALID_NUMBER_FORMAT__VAL_MSG.fill(value, ExceptionUtil.reasonKey(ex)), ex);
					return null;
				}
			case INT:
				try {
					return Integer.parseInt(value);
				} catch (NumberFormatException ex) {
					log.error(I18NConstants.INVALID_NUMBER_FORMAT__VAL_MSG.fill(value, ExceptionUtil.reasonKey(ex)), ex);
					return null;
				}
			case LONG:
				try {
					return Long.parseLong(value);
				} catch (NumberFormatException ex) {
					log.error(I18NConstants.INVALID_NUMBER_FORMAT__VAL_MSG.fill(value, ExceptionUtil.reasonKey(ex)), ex);
					return null;
				}
			case CLOB:
			case STRING:
			case CHAR:
				return value;
			case ID:
				try {
					return LongID.fromExternalForm(value);
				} catch (NumberFormatException ex) {
					log.error(I18NConstants.INVALID_ID_FORMAT__VAL_MSG.fill(value, ExceptionUtil.reasonKey(ex)), ex);
					return null;
				}
		}

		throw new UnreachableAssertion("Unsupported DB type: " + dbType);
	}

	/**
	 * Adds a named object to this scenario.
	 * 
	 * @param id
	 *        The name of the given object within this scenario.
	 * @param obj
	 *        The new object.
	 */
	public void addObject(String id, TLObject obj) {
		if (id != null) {
			_objectById.put(id, obj);
		}
	}

	/**
	 * Utility to read an import definition from the given XML contents.
	 * 
	 * @param source
	 *        The XML definition to read.
	 * @return Descriptions of objects to import. See {@link #importInstances(ObjectsConf)}.
	 * 
	 * @see #importInstances(ObjectsConf)
	 */
	public static List<ValueConf> loadConfigs(Content source) throws ConfigurationException {
		return loadConfig(source).getObjects();
	}

	/**
	 * Utility to read an import definition from the given XML contents.
	 * 
	 * @param source
	 *        The XML definition to read.
	 * @return Descriptions of objects to import. See {@link #importInstances(ObjectsConf)}.
	 * 
	 * @see #importInstances(ObjectsConf)
	 */
	public static ObjectsConf loadConfig(Content source) throws ConfigurationException {
		ConfigurationReader reader = new ConfigurationReader(
			new DefaultInstantiationContext(XMLInstanceImporter.class),
			Collections.singletonMap(
				"objects",
				TypedConfiguration.getConfigurationDescriptor(ObjectsConf.class)));
		reader.setSource(source);
		ObjectsConf config = (ObjectsConf) reader.read();
		return config;
	}

	/**
	 * Identification of an object within a composite reference of its owner.
	 * 
	 * @param kind
	 *        The qualified name of the object's type.
	 * @param id
	 *        The {@link ObjectConf#getGlobalId() global ID} of the object.
	 */
	private record ChildKey(String kind, String id) {
		// Pure value.
	}

	/**
	 * A part that was created, because the existing object with the same global ID is part of another
	 * object.
	 * 
	 * @param config
	 *        The description of the part.
	 * @param created
	 *        The new part.
	 * @param existing
	 *        The object that was found by the global ID of the description.
	 */
	private record AdditionalPart(ObjectConf config, TLObject created, TLObject existing) {
		// Pure value.
	}

	/**
	 * A composite reference that contains an object.
	 * 
	 * @param owner
	 *        The object that has the composite reference.
	 * @param attribute
	 *        The name of the composite reference.
	 * @param ref
	 *        The reference that adds the object, <code>null</code>, if the object is described there,
	 *        or was there before the import.
	 */
	private record PartLocation(TLObject owner, String attribute, ValueConf ref) {

		boolean isSamePlace(PartLocation other) {
			return owner == other.owner && attribute.equals(other.attribute);
		}

		/**
		 * Whether the given object is currently stored here.
		 */
		boolean contains(TLObject part) {
			return asCollection(owner.tValueByName(attribute)).contains(part);
		}
	}

	/**
	 * An object description whose content is not imported, because it describes an existing object
	 * that is not updated, or is part of the description of such an object.
	 */
	private class ExistingObject {

		private final ObjectConf _config;

		/**
		 * The object whose description contains this one, <code>null</code> if the existing object
		 * is already known.
		 */
		private final ExistingObject _container;

		/**
		 * The value of the {@link #_container} in which this object is described.
		 */
		private final AttributeValueConf _valueConf;

		/**
		 * @see #resolve()
		 */
		private TLObject _object;

		/**
		 * The matched parts of this object for each composite reference in its description.
		 * 
		 * @see #findPart(TLStructuredTypePart, AttributeValueConf, ObjectConf)
		 */
		private final Map<AttributeValueConf, Map<ObjectConf, TLObject>> _parts = new IdentityHashMap<>();

		/**
		 * Creates an {@link ExistingObject} that is already resolved.
		 */
		ExistingObject(ObjectConf config, TLObject object) {
			_config = config;
			_container = null;
			_valueConf = null;
			_object = object;
		}

		/**
		 * Creates an {@link ExistingObject} described within the given value of another one.
		 */
		ExistingObject(ObjectConf config, ExistingObject container, AttributeValueConf valueConf) {
			_config = config;
			_container = container;
			_valueConf = valueConf;
		}

		/**
		 * The description of this object.
		 */
		ObjectConf getConfig() {
			return _config;
		}

		/**
		 * The object in the target system, or <code>null</code>, if there is none.
		 */
		TLObject resolve() {
			if (_object == null) {
				_object = find();
			}
			return _object;
		}

		private TLObject find() {
			TLObject owner = _container.resolve();
			if (owner == null) {
				return null;
			}
			TLStructuredTypePart part = owner.tType().getPart(_valueConf.getName());
			if (part == null) {
				return null;
			}
			if (part instanceof TLReference reference && reference.isComposite()) {
				return _container.findPart(part, _valueConf, _config);
			}

			String globalId = _config.getGlobalId();
			String kind = _config.getType();
			if (globalId == null || resolver(kind) == NoInstanceResolver.INSTANCE) {
				return null;
			}
			return resolver(kind).resolve(_log, _context, kind, globalId);
		}

		private TLObject findPart(TLStructuredTypePart part, AttributeValueConf valueConf, ObjectConf config) {
			Map<ObjectConf, TLObject> matches = _parts.get(valueConf);
			if (matches == null) {
				matches = matchChildren(_object, part, valueConf, ambiguous -> {
					// Reported as error for the reference that requires the object.
				});
			}
			TLObject result = matches.get(config);
			if (result != null) {
				_parts.put(valueConf, matches);
			}
			// Otherwise, match again when the reference is retried: the value of an object created by
			// this import may not be stored yet.
			return result;
		}
	}

	/**
	 * A storage location, where a value can be stored.
	 */
	private class Storage {

		private final TLObject _owner;

		private final TLStructuredTypePart _part;

		private final AttributeValueConf _valueConf;

		private final Map<ValueConf, Object> _resolved = new IdentityHashMap<>();

		/**
		 * @see #findChild(ObjectConf)
		 */
		private Map<ObjectConf, TLObject> _existingChildren;

		/**
		 * Creates a {@link Storage}.
		 * 
		 * @param owner
		 *        See {@link #getOwner()}.
		 * @param part
		 *        See {@link #getPart()}.
		 * @param valueConf
		 *        The description of the value to store.
		 */
		Storage(TLObject owner, TLStructuredTypePart part, AttributeValueConf valueConf) {
			_owner = owner;
			_part = part;
			_valueConf = valueConf;
		}

		/**
		 * The object that owns this storage location.
		 */
		TLObject getOwner() {
			return _owner;
		}

		/**
		 * The attribute that describes this storage location.
		 */
		TLStructuredTypePart getPart() {
			return _part;
		}

		/**
		 * Whether objects stored here are parts of the {@link #getOwner() owner}.
		 */
		boolean isComposite() {
			return _part instanceof TLReference reference && reference.isComposite();
		}

		/**
		 * The already resolved elements of the value, indexed by the identity of their description.
		 */
		Map<ValueConf, Object> getResolved() {
			return _resolved;
		}

		/**
		 * The object stored here before the import that is described by the given configuration.
		 * 
		 * @return The existing object, or <code>null</code>, if there is none.
		 */
		TLObject findChild(ObjectConf config) {
			if (_existingChildren == null) {
				// Match all children at once, before importing the first one modifies the attributes
				// from which the IDs are built.
				_existingChildren = matchChildren(_owner, _part, _valueConf, this::warnAmbiguous);
			}
			return _existingChildren.get(config);
		}

		private void warnAmbiguous(ChildKey key) {
			_log.log(Level.WARN, I18NConstants.AMBIGUOUS_CHILD__OWNER_ATTR_TYPE_ID_LOC.fill(
				MetaLabelProvider.INSTANCE.getLabel(_owner), TLModelUtil.qualifiedName(_part), key.kind(), key.id(),
				_valueConf.location()));
		}

		/**
		 * The setter that accepts the value to be stored.
		 */
		void set(Object value) {
			Object storageValue;

			if (_part.isMultiple()) {
				storageValue = asCollection(value);
			} else {
				if (value instanceof Collection<?> coll) {
					if (coll.size() > 1) {
						_log.error(
							I18NConstants.ERROR_STORING_COLLECTION_TO_SINGLE_REF__ATTR_LOC.fill(_part,
								_valueConf.location()));
						storageValue = CollectionUtil.getFirst(coll);
					} else {
						storageValue = CollectionUtil.getSingleValueFromCollection(coll);
					}
				} else {
					storageValue = value;
				}
			}

			try {
				if (_updateExisting && isComposite()) {
					List<Object> removed = new ArrayList<>(asCollection(_owner.tValue(_part)));
					_owner.tUpdate(_part, storageValue);
					removed.removeAll(new HashSet<>(asCollection(storageValue)));
					for (Object child : removed) {
						_removedChildren.add((TLObject) child);
					}
				} else {
					_owner.tUpdate(_part, storageValue);
				}
			} catch (Exception ex) {
				_log.error(
					I18NConstants.FAILED_SETTING_VALUE__VAL_ATTR_LOC_MSG.fill(value, _part, _valueConf.location(),
						ExceptionUtil.reasonKey(ex)),
					ex);
			}
		}
	}

}
