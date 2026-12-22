/*
 * SPDX-FileCopyrightText: 2019 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.wysiwyg.ui;

import static java.util.Collections.*;

import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.annotation.Binding;
import com.top_logic.basic.config.json.JsonBinding;
import com.top_logic.basic.io.binary.AbstractBinaryData;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.tools.NameBuilder;
import com.top_logic.basic.util.WithEmptiness;
import com.top_logic.element.structured.StructuredElement;
import com.top_logic.knowledge.gui.layout.upload.DefaultDataItem;

/**
 * Structure containing used images and the source code for a HTML attribute.
 *
 * <p>
 * An image is identified by its key in {@link #getImages()}, which the source code uses to refer to
 * it. The key is also the name of the image: an image inserted under a key that differs from its
 * {@link BinaryData#getName() name} is stored as {@link BinaryData} with the key as name and the
 * content type and content of the inserted image. This way, a text compares equal to the text read
 * back from a storage that names its images by their keys.
 * </p>
 *
 * @author <a href="mailto:sfo@top-logic.com">Sven Förster</a>
 */
@Binding(StructuredTextValueBinding.class)
@JsonBinding(StructuredTextJsonBinding.class)
public class StructuredText implements WithEmptiness {

	private String _sourceCode;

	private ImageMap _images;

	/**
	 * Creates an instance of {@link StructuredText}.
	 * 
	 * @param sourceCode
	 *        See {@link #getSourceCode()}.
	 * @param images
	 *        The images to copy into {@link #getImages()}.
	 */
	public StructuredText(String sourceCode, Map<String, ? extends BinaryData> images) {
		setSourceCode(sourceCode);
		setImages(images);
	}

	/**
	 * Creates an instance of {@link StructuredText} containing no images.
	 */
	public StructuredText(String sourceCode) {
		this(sourceCode, Collections.emptyMap());
	}

	/**
	 * Creates an instance of {@link StructuredText} with no content.
	 */
	public StructuredText() {
		this(StringServices.EMPTY_STRING);
	}

	/**
	 * The source code of this content.
	 */
	public String getSourceCode() {
		return _sourceCode;
	}

	/**
	 * Whether this text has no {@link #getSourceCode() source code}.
	 *
	 * <p>
	 * An empty {@link StructuredText} is treated like <code>null</code> and the empty string in
	 * TL-Script (see {@link WithEmptiness}). This matches the emptiness definition used by the HTML
	 * attribute storage and the mandatory-field constraint.
	 * </p>
	 */
	@Override
	public boolean isEmpty() {
		return StringServices.isEmpty(_sourceCode);
	}

	/**
	 * @see #getSourceCode()
	 */
	public void setSourceCode(String sourceCode) {
		_sourceCode = Objects.requireNonNull(sourceCode);
	}

	/**
	 * Map containing images for this structured text by their keys.
	 * 
	 * <p>
	 * The map is live and modifiable. Every image inserted into it is named by its key, see
	 * {@link StructuredText}.
	 * </p>
	 */
	public Map<String, BinaryData> getImages() {
		return _images;
	}

	/**
	 * Replaces the {@link #getImages() images} of this text with a copy of the given ones.
	 * 
	 * <p>
	 * Each image is named by its key, see {@link StructuredText}.
	 * </p>
	 * 
	 * @see #getImages()
	 */
	public void setImages(Map<String, ? extends BinaryData> images) {
		_images = new ImageMap(Objects.requireNonNull(images));
	}

	/**
	 * Adds the given image data to this {@link StructuredText}.
	 * 
	 * @param key
	 *        The file name of the image, used in the <code>src</code> attribute of an
	 *        <code>img</code> tag in the {@link #getSourceCode()}.
	 * @param image
	 *        Image to be added to the existing list of already used images. If its name differs
	 *        from the given key, it is stored named by the key, see {@link StructuredText}.
	 */
	public void addImage(String key, BinaryData image) {
		_images.put(key, image);
	}

	/**
	 * Creates a copy of this {@link StructuredElement}.
	 */
	public StructuredText copy() {
		return new StructuredText(getSourceCode(), getImages());
	}

	@Override
	public int hashCode() {
		final int prime = 31;
		int result = 1;
		result = prime * result + _images.hashCode();
		result = prime * result + _sourceCode.hashCode();
		return result;
	}

	@Override
	public boolean equals(Object obj) {
		if (this == obj)
			return true;
		if (obj == null)
			return false;
		if (getClass() != obj.getClass())
			return false;
		StructuredText other = (StructuredText) obj;
		if (!_images.equals(other._images))
			return false;
		if (!_sourceCode.equals(other._sourceCode))
			return false;
		return true;
	}

	@Override
	public String toString() {
		return new NameBuilder(this)
			.add("content",
				_sourceCode.length() < 256 ? _sourceCode.replace("\r", "&#13;").replace("\n", "&#10;")
					: _sourceCode.substring(0, 256).replace("\r", "&#13;").replace("\n", "&#10;") + "...")
			.add("length", _sourceCode.length())
			.add("images", _images.size())
			.build();
	}

	/** If the {@link StructuredText} is null, the empty {@link String} is returned. */
	public static String getSourceCodeNullSafe(StructuredText structuredText) {
		if (structuredText == null) {
			return StringServices.EMPTY_STRING;
		}
		return structuredText.getSourceCode();
	}

	/** If the {@link StructuredText} is null, {@link Collections#emptyMap()} is returned. */
	public static Map<String, BinaryData> getImagesNullSafe(StructuredText structuredText) {
		if (structuredText == null) {
			return emptyMap();
		}
		return structuredText.getImages();
	}

	/**
	 * The image to store under the given key: the given image, if it is named by the key, otherwise
	 * a {@link BinaryData} with the key as name and the content type and content of the given image.
	 */
	private static BinaryData namedByKey(String key, BinaryData image) {
		if (image == null) {
			return null;
		}
		if (AbstractBinaryData.normalizedName(key).equals(AbstractBinaryData.normalizedName(image.getName()))) {
			return image;
		}
		return new DefaultDataItem(key, image, image.getContentType());
	}

	/**
	 * Map of the images of a {@link StructuredText} that names every inserted image by its key.
	 * 
	 * <p>
	 * All modifications, including those through the {@link Map} default methods and
	 * {@link java.util.Map.Entry#setValue(Object)} of the entry set, go through
	 * {@link #put(String, BinaryData)} or {@link ImageEntry#setValue(BinaryData)}.
	 * </p>
	 */
	private static final class ImageMap extends AbstractMap<String, BinaryData> {

		private final Map<String, BinaryData> _delegate = new LinkedHashMap<>();

		private final Set<Entry<String, BinaryData>> _entries = new AbstractSet<>() {
			@Override
			public Iterator<Entry<String, BinaryData>> iterator() {
				Iterator<Entry<String, BinaryData>> entries = _delegate.entrySet().iterator();
				return new Iterator<>() {
					@Override
					public boolean hasNext() {
						return entries.hasNext();
					}

					@Override
					public Entry<String, BinaryData> next() {
						return new ImageEntry(entries.next());
					}

					@Override
					public void remove() {
						entries.remove();
					}
				};
			}

			@Override
			public int size() {
				return _delegate.size();
			}

			@Override
			public boolean contains(Object o) {
				return _delegate.entrySet().contains(o);
			}

			@Override
			public boolean remove(Object o) {
				return _delegate.entrySet().remove(o);
			}

			@Override
			public void clear() {
				_delegate.clear();
			}
		};

		/**
		 * Creates a {@link ImageMap} with a copy of the given images.
		 */
		ImageMap(Map<String, ? extends BinaryData> images) {
			putAll(images);
		}

		@Override
		public int size() {
			return _delegate.size();
		}

		@Override
		public boolean containsKey(Object key) {
			return _delegate.containsKey(key);
		}

		@Override
		public boolean containsValue(Object value) {
			return _delegate.containsValue(value);
		}

		@Override
		public BinaryData get(Object key) {
			return _delegate.get(key);
		}

		@Override
		public BinaryData put(String key, BinaryData value) {
			return _delegate.put(key, namedByKey(key, value));
		}

		@Override
		public BinaryData remove(Object key) {
			return _delegate.remove(key);
		}

		@Override
		public void clear() {
			_delegate.clear();
		}

		@Override
		public Set<Entry<String, BinaryData>> entrySet() {
			return _entries;
		}
	}

	/**
	 * Entry of an {@link ImageMap} that names an image set through {@link #setValue(BinaryData)} by
	 * its key.
	 */
	private static final class ImageEntry implements Map.Entry<String, BinaryData> {

		private final Map.Entry<String, BinaryData> _entry;

		/**
		 * Creates a {@link ImageEntry}.
		 */
		ImageEntry(Map.Entry<String, BinaryData> entry) {
			_entry = entry;
		}

		@Override
		public String getKey() {
			return _entry.getKey();
		}

		@Override
		public BinaryData getValue() {
			return _entry.getValue();
		}

		@Override
		public BinaryData setValue(BinaryData value) {
			return _entry.setValue(namedByKey(getKey(), value));
		}

		@Override
		public boolean equals(Object obj) {
			return obj instanceof Map.Entry<?, ?> other
				&& Objects.equals(getKey(), other.getKey())
				&& Objects.equals(getValue(), other.getValue());
		}

		@Override
		public int hashCode() {
			return Objects.hashCode(getKey()) ^ Objects.hashCode(getValue());
		}

		@Override
		public String toString() {
			return getKey() + "=" + getValue();
		}
	}

}
