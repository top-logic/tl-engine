/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations.binary;

import static com.top_logic.model.search.expr.SearchExpression.*;
import static com.top_logic.model.search.expr.WithFlatMapSemantics.*;
import static com.top_logic.model.search.expr.config.operations.binary.I18NConstants.ERROR_UNZIP_FAILED__NAME_MSG;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Base64.Encoder;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.Named;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.io.BinaryContent;
import com.top_logic.basic.io.StreamUtilities;
import com.top_logic.basic.io.binary.AbstractBinaryData;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.mime.MimeTypesModule;
import com.top_logic.element.meta.TypeSpec;
import com.top_logic.model.search.expr.I18NConstants;
import com.top_logic.model.search.expr.config.operations.ResultType;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;
import com.top_logic.model.search.expr.config.operations.Unfiltered;
import com.top_logic.util.error.TopLogicException;

/**
 * TL-Script functions creating, encoding and packing binary data.
 */
@ScriptPrefix("")
public class BinaryDataFunctions extends TLScriptFunctions {

	/** Content type of GZIP compressed data. */
	private static final String CONTENT_TYPE_GZIP = "application/gzip";

	/** Name suffix of GZIP compressed data. */
	private static final String GZ_SUFFIX = ".gz";

	/** Prefix of a data URL. */
	private static final String DATA_PREFIX = "data:";

	/** Separator between the content type and the data in a data URL. */
	private static final String BASE64_MARKER = ";base64,";

	/**
	 * Constructs a binary value (a file) with the specified values. Such a value can be stored in an
	 * attribute of type <code>tl.core:Binary</code> and offered for download.
	 *
	 * @param name
	 *        Name of the file. Type: String.
	 * @param data
	 *        File content. If the value is itself a binary value, it will be taken unchanged. If the
	 *        content type is application/json, a JSON representation will be created for the object.
	 *        Otherwise, the string representation of the value will be used and stored in the specified
	 *        character set.
	 * @param contentType
	 *        MIME type of the file, e.g. "<code>text/plain</code>" for a text file or
	 *        "<code>application/json</code>" for an object in JSON format. Type: String. Default: Derived
	 *        from the file name.
	 * @param encoding
	 *        The character set to use for textual content. Has no meaning for other content. Type:
	 *        Character string. Default: "<code>utf-8</code>".
	 * @param size
	 *        Length of binary data, <code>-1</code>, if not known. Type: Number. Default: -1.
	 * @return A representation of a file. In the above example, it is a text file named
	 *         "<code>hello.txt</code>" and the content "<code>Hello world!</code>" encoded in the character
	 *         set "<code>utf-8</code>". If the value is used as a return value of a custom action of a
	 *         button, the data will be offered to the user as a download.
	 */
	@Label("Binary data construction")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static BinaryDataSource binary(@Mandatory Object name, @Mandatory Object data, Object contentType,
			Object encoding, Object size) {
		return Binary.create(asString(name), data, asString(contentType, null), asString(encoding, null), size);
	}

	/**
	 * Encodes the passed binary data using the Base64 encoding scheme and returns the result as a
	 * string.
	 *
	 * <pre>binary(name: "file.txt", data: "Mein Text", encoding: "utf-8").base64Encode()</pre>
	 *
	 * <p>
	 * Returns the Base64 encoding of "My Text" in UTF-8 character set: "TWVpbiBUZXh0".
	 * </p>
	 *
	 * @param input
	 *        The binary data to be encoded. Type: Binary data.
	 * @param mime
	 *        Whether MIME-compatible encoding should take place
	 * @return Type: string.
	 */
	@Label("Base64 encoding")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	@ResultType(TypeSpec.STRING_TYPE)
	public static Object base64Encode(Object input, boolean mime) {
		Encoder encoding = mime ? Base64.getMimeEncoder() : Base64.getEncoder();
		return evalPotentialFlatMap(input, value -> encode(value, encoding));
	}

	private static String encode(Object data, Encoder encoding) {
		if (data == null) {
			return null;
		}
		ByteArrayOutputStream buffer = new ByteArrayOutputStream();
		try (OutputStream encoder = encoding.wrap(buffer)) {
			if (data instanceof BinaryDataSource source) {
				source.deliverTo(encoder);
			} else if (data instanceof BinaryContent content) {
				try (InputStream in = content.getStream()) {
					StreamUtilities.copyStreamContents(in, encoder);
				}
			} else {
				throw new TopLogicException(I18NConstants.ERROR_NOT_A_BINARY_VALUE__VAL_EXPR.fill(data, argument(0)));
			}
		} catch (IOException ex) {
			throw new TopLogicException(
				I18NConstants.ENCODING_FAILED__MSG_EXPR.fill(ExceptionUtil.reasonKey(ex), argument(0)));
		}
		return buffer.toString(StandardCharsets.US_ASCII);
	}

	/**
	 * Decodes the Base64 encoded string and returns the corresponding binary data.
	 *
	 * <pre>"TWVpbiBUZXh0".base64Decode(name: "file.txt")</pre>
	 *
	 * <p>
	 * <b>Output:</b> A text file with content "My Text".
	 * </p>
	 *
	 * @param input
	 *        Base64 encoded content. Type: String.
	 * @param name
	 *        name of the file to create. Type: string.
	 * @param contentType
	 *        Content-Type of the file to be created. Type: String. Default: The type given in a data URL,
	 *        otherwise it is inferred from the name, e.g. "text/plain" for "*.txt".
	 * @return The binary value extracted from the Base64 encoding.
	 */
	@Label("Base64 decoding")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static BinaryData base64Decode(@Mandatory Object input, @StringDefault("data") Object name,
			Object contentType) {
		String encoded = asString(input);
		if (encoded.isEmpty()) {
			return null;
		}
		String data = encoded;
		String type = asString(contentType);
		if (encoded.startsWith(DATA_PREFIX)) {
			int separator = encoded.indexOf(BASE64_MARKER);
			if (separator >= 0) {
				data = encoded.substring(separator + BASE64_MARKER.length());
				if (type.isEmpty()) {
					type = encoded.substring(DATA_PREFIX.length(), separator);
				}
			}
		}
		String fileName = asString(name);
		if (type.isEmpty()) {
			type = MimeTypesModule.getInstance().getMimeType(fileName);
		}
		return BinaryDataFactory.decodeBase64(data, type, fileName);
	}

	/**
	 * Constructs a ZIP archive consisting of the specified files.
	 *
	 * @param name
	 *        Name of the file. Type: String.
	 * @param entries
	 *        List of files to be packed into the archive. These can either consist of
	 *        {@link #zipEntry ZIP entries} or directly represent binary values. To represent a folder
	 *        structure in the
	 *        archive, the names of the files must consist of a path separated by <code>"/"</code>. Binary
	 *        values in the content only need to be explicitly packed into a ZIP entry if additional
	 *        information such as comments or compression is to be customized per file. Type: List of ZIP
	 *        entries or binary values.
	 * @param comment
	 *        Comment about the content. Will be stored in the archive, but has no further meaning. Default:
	 *        -/-.
	 * @param compress
	 *        Whether the contents should be compressed.
	 * @param level
	 *        Strength of compression (0 to 9). Type: Number.
	 * @param charset
	 *        The character set used for filenames. Type: Character string.
	 * @return A representation of a ZIP file. In the above example, it is an archive named
	 *         "<code>archive.zip</code>" consisting of the files "<code>hello.txt</code>" and
	 *         "<code>data.json</code>" in the subfolder "<code>folder</code>". If the value is used as a
	 *         return value of a custom action of a button, the data can be offered to the user as a
	 *         download.
	 */
	@Label("Create ZIP archive")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static BinaryDataSource zipArchive(@Mandatory Object name, @Mandatory Object entries, String comment,
			@BooleanDefault(true) boolean compress, @IntDefault(9) Object level, @StringDefault("utf-8") Object charset) {
		return new ZipArchive(asString(name), asList(entries), comment, compress, compressionLevel(level),
			Charset.forName(asString(charset)));
	}

	private static int compressionLevel(Object level) {
		return Math.max(0, Math.min(9, asInt(CALL, level)));
	}

	/**
	 * Constructs an entry for a ZIP archive, see <code>{@link #zipArchive zipArchive()}</code>.
	 *
	 * @param contents
	 *        File to be packed into the archive. The file name also determines the folder inside the
	 *        archive. The paths in the archive must be separated by <code>"/"</code>.
	 * @param comment
	 *        Comment about the content. Will be stored in the archive, but has no further meaning. Default:
	 *        -/-.
	 * @param time
	 *        Timestamp of the file in the archive. A number is interpreted as the number of milliseconds
	 *        since 1/1/1970 at 00:00 UTC. Type: Date or number. Default: <code>now()</code>.
	 * @param compress
	 *        Whether the content should be compressed.
	 * @return An entry of a ZIP file.
	 */
	@Label("Create ZIP entry")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	@ResultType("tl.core:Binary")
	public static ZipEntrySource zipEntry(@Mandatory BinaryDataSource contents, String comment, Object time,
			@BooleanDefault(true) boolean compress) {
		Long modified = asMillis(time);
		return zip -> {
			ZipEntry entry = new ZipEntry(contents.getName());
			entry.setComment(comment);
			if (modified != null) {
				entry.setLastModifiedTime(FileTime.fromMillis(modified));
			}
			entry.setMethod(compress ? ZipEntry.DEFLATED : ZipEntry.STORED);
			ZipArchive.deliver(zip, entry, contents);
		};
	}

	private static Long asMillis(Object time) {
		if (time instanceof Date date) {
			return date.getTime();
		} else if (time instanceof Calendar calendar) {
			return calendar.getTimeInMillis();
		} else {
			return time == null ? null : asLong(CALL, time);
		}
	}

	/**
	 * Unpacks a ZIP file and makes the contained files available as a list of JSON objects.
	 *
	 * <p>
	 * <b>Calculate total size</b>
	 * </p>
	 *
	 * <pre>$zip.unzip().map(entry -&gt; $entry["size"]).sum()</pre>
	 *
	 * <p>
	 * <b>Output:</b> The total size to be expected when unpacking the transferred ZIP file
	 * <code>$zip</code>.
	 * </p>
	 *
	 * @param zip
	 *        The ZIP file to be unpacked
	 * @return An entry with the following fields for each file contained in the ZIP file:
	 *
	 *         <ul>
	 *         <li><p><code><code>data</code></code> The unpacked binary data of the entry, named after the
	 *         entry and with the content type that belongs to the name of the entry.</p> </li>
	 *         <li><p><code><code>name</code></code> The file name of the unpacked file.</p> </li>
	 *         <li><p><code>comment</code> An optional comment</p> </li>
	 *         <li><p><code>compressedSize</code> The size of the compressed content.</p> </li>
	 *         <li><p><code>crc</code> The CRC checksum of the content.</p> </li>
	 *         <li><p><code>extra</code> Optional binary data assigned to the content.</p> </li>
	 *         <li><p><code>creationTime</code> The date the content was last modified.</p> </li>
	 *         <li><p><code>lastAccessTime</code> The date the content was last accessed.</p> </li>
	 *         <li><p><code>lastModifiedTime</code> The date the content was last modified.</p> </li>
	 *         <li><p><code>method</code> The compression method, either <code>"deflated"</code> or
	 *         <code>"stored"</code>.</p> </li>
	 *         <li><p><code>size</code> The unpacked size of the content.</p> </li>
	 *         </ul>
	 */
	@Label("Unpack ZIP archive")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static List<Map<String, Object>> unzip(@Mandatory BinaryContent zip) {
		List<Map<String, Object>> result = new ArrayList<>();
		try {
			ZipInputStream zipStream = new ZipInputStream(zip.getStream());
			while (true) {
				ZipEntry entry = zipStream.getNextEntry();
				if (entry == null) {
					break;
				}

				if (entry.isDirectory()) {
					continue;
				}

				Map<String, Object> entryObj = new HashMap<>();
				if (entry.getComment() != null) {
					entryObj.put("comment", entry.getComment());
				}
				entryObj.put("name", entry.getName());

				if (entry.getCreationTime() != null) {
					entryObj.put("creationTime", new Date(entry.getCreationTime().toMillis()));
				}
				if (entry.getExtra() != null) {
					entryObj.put("extra",
						BinaryDataFactory.createBinaryData(
							entry.getExtra(), BinaryData.CONTENT_TYPE_OCTET_STREAM, "extra"));
				}
				if (entry.getLastAccessTime() != null) {
					entryObj.put("lastAccessTime", new Date(entry.getLastAccessTime().toMillis()));
				}
				if (entry.getLastModifiedTime() != null) {
					entryObj.put("lastModifiedTime", new Date(entry.getLastModifiedTime().toMillis()));
				}

				entryObj.put("method", entry.getMethod() == ZipEntry.DEFLATED ? "deflated" : "stored");
				entryObj.put("size", Double.valueOf(entry.getSize()));
				entryObj.put("compressedSize", Double.valueOf(entry.getCompressedSize()));
				entryObj.put("crc", entry.getCrc());

				long entrySize = entry.getSize();
				byte[] buffer;
				if (entrySize >= 0) {
					buffer = new byte[(int) entrySize];
					StreamUtilities.readFully(zipStream, buffer);
				} else {
					try (ByteArrayOutputStream bufferStream = new ByteArrayOutputStream()) {
						StreamUtilities.copyStreamContents(zipStream, bufferStream);
						buffer = bufferStream.toByteArray();
					}
				}
				BinaryData entryData = BinaryDataFactory.createBinaryDataWithName(buffer, entry.getName());
				entryObj.put("data", entryData);

				result.add(entryObj);
			}
		} catch (IOException ex) {
			throw new TopLogicException(
				ERROR_UNZIP_FAILED__NAME_MSG.fill(zip.getName(), ExceptionUtil.reasonKey(ex)), ex);
		}

		return result;
	}

	/**
	 * Compresses the given binary data using the GZIP compression format. The result is a binary
	 * value with content type <code>application/gzip</code>.
	 *
	 * <pre>binary(name: "hello.txt", data: "Hello world!", encoding: "utf-8").gzip()</pre>
	 *
	 * <p>
	 * Returns a binary value named "hello.txt.gz" containing the compressed contents of the text
	 * file.
	 * </p>
	 *
	 * @param input
	 *        The binary data to be compressed. Type: Binary data.
	 * @param name
	 *        The name of the resulting binary value. Type: String. Default: The name of the input with the
	 *        suffix <code>.gz</code> appended.
	 * @param level
	 *        The compression level (0 for no compression up to 9 for best compression). Type: Number.
	 * @return The GZIP-compressed contents of the input.
	 */
	@Label("GZIP compression")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static BinaryDataSource gzip(@Mandatory Object input, Object name, @IntDefault(9) Object level) {
		if (input == null) {
			return null;
		}
		if (!(input instanceof BinaryDataSource) && !(input instanceof BinaryContent)) {
			throw new TopLogicException(I18NConstants.ERROR_NOT_A_BINARY_VALUE__VAL_EXPR.fill(input, argument(0)));
		}
		String resultName = asString(name, ((Named) input).getName() + GZ_SUFFIX);
		int compressionLevel = compressionLevel(level);
		return new BinaryDataSource() {
			@Override
			public String getName() {
				return resultName;
			}

			@Override
			public long getSize() {
				return -1;
			}

			@Override
			public String getContentType() {
				return CONTENT_TYPE_GZIP;
			}

			@Override
			public void deliverTo(OutputStream out) throws IOException {
				try (GZIPOutputStream zip = new GZIPOutputStream(out) {
					{
						def.setLevel(compressionLevel);
					}
				}) {
					if (input instanceof BinaryDataSource source) {
						source.deliverTo(zip);
					} else {
						try (InputStream in = ((BinaryContent) input).getStream()) {
							StreamUtilities.copyStreamContents(in, zip);
						}
					}
				}
			}
		};
	}

	/**
	 * Decompresses the given binary data that was compressed using the GZIP compression format, see
	 * {@link #gzip GZIP compression}.
	 *
	 * <pre>binary(name: "hello.txt", data: "Hello world!", encoding: "utf-8").gzip().gunzip()</pre>
	 *
	 * <p>
	 * Returns a binary value named "hello.txt" with the original contents of the text file.
	 * </p>
	 *
	 * @param input
	 *        The GZIP-compressed binary data to be decompressed. Type: Binary data.
	 * @param name
	 *        The name of the resulting binary value. Type: String. Default: The name of the input with the
	 *        suffix <code>.gz</code> removed, if present.
	 * @param contentType
	 *        The content type of the resulting binary value. Type: String. Default: Derived from the name
	 *        of the result.
	 * @return The decompressed contents of the input.
	 */
	@Label("GZIP decompression")
	@SideEffectFree(canEvaluateAtCompileTime = true)
	@Unfiltered
	public static BinaryData gunzip(@Mandatory Object input, Object name, Object contentType) {
		if (input == null) {
			return null;
		}
		BinaryContent content;
		if (input instanceof BinaryContent given) {
			content = given;
		} else if (input instanceof BinaryDataSource source) {
			content = source.toData();
		} else {
			throw new TopLogicException(I18NConstants.ERROR_NOT_A_BINARY_VALUE__VAL_EXPR.fill(input, argument(0)));
		}
		String resultName = asString(name, uncompressedName(((Named) input).getName()));
		String resultType = asString(contentType, MimeTypesModule.getInstance().getMimeType(resultName));
		return new AbstractBinaryData() {
			@Override
			public String getName() {
				return resultName;
			}

			@Override
			public long getSize() {
				return -1;
			}

			@Override
			public String getContentType() {
				return resultType;
			}

			@Override
			public InputStream getStream() throws IOException {
				return new GZIPInputStream(content.getStream());
			}
		};
	}
	private static String uncompressedName(String name) {
		return name.endsWith(GZ_SUFFIX) ? name.substring(0, name.length() - GZ_SUFFIX.length()) : name;
	}

}
