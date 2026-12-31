/*
 * SPDX-FileCopyrightText: 2024 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.base.mail.script;

import static com.top_logic.model.search.expr.SearchExpression.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.function.Function;

import jakarta.activation.DataHandler;
import jakarta.activation.DataSource;
import jakarta.activation.MimeType;
import jakarta.activation.MimeTypeParseException;
import jakarta.mail.Address;
import jakarta.mail.BodyPart;
import jakarta.mail.EncodingAware;
import jakarta.mail.Message.RecipientType;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.util.StreamProvider.EncoderTypes;

import com.top_logic.base.mail.MailSenderService;
import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.mig.html.Media;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.util.error.TopLogicException;

/**
 * Creates and sends an e-mail described by a call of {@link MailFunctions#sendMail}.
 */
public final class SendMail {

	private static final String TEXT_PLAIN__UTF8 = textPlain();

	/**
	 * Sends a mail.
	 *
	 * @return Whether the mail was sent.
	 */
	static boolean send(String subject, Object toAddresses, Object body, Object attachmentParts, Object ccAddresses,
			Object bccAddresses) {
		List<Address> to = asAddresses(toAddresses);
		Collection<?> attachments = asCollection(attachmentParts);
		List<Address> cc = asAddresses(ccAddresses);
		List<Address> bcc = asAddresses(bccAddresses);

		MailSenderService mailService = MailSenderService.getInstance();
		MimeMessage message = mailService.createEmptyMessage();
		try {
			message.setSubject(subject, StringServices.UTF8);

			addRecipients(message, RecipientType.TO, to);
			addRecipients(message, RecipientType.CC, cc);
			addRecipients(message, RecipientType.BCC, bcc);

			if (attachments.isEmpty()) {
				message.setDataHandler(asDataHandler(body));
			} else {
				Multipart multipart = new MimeMultipart();
				BodyPart bodyPart = asBodyPart(body, false);
				multipart.addBodyPart(bodyPart);
				
				for (Object attachment : attachments) {
					BodyPart attachmentPart = asBodyPart(attachment, true);
					multipart.addBodyPart(attachmentPart);
				}

				message.setContent(multipart);
			}
			
			return mailService.send(message, new ArrayList<>(), false);
		} catch (MessagingException ex) {
			throw new TopLogicException(I18NConstants.ERROR_SENDING_MAIL__TO_MSG
				.fill(to, ExceptionUtil.reasonKey(ex)), ex);
		}
	}

	private static BodyPart asBodyPart(Object object, boolean withDefaultFileName) throws MessagingException {
		if (object instanceof BodyPart body) {
			return body;
		}

		MimeBodyPart result = new MimeBodyPart();
		if (object instanceof Map<?, ?> map) {
			Object cid = map.get("cid");
			if (cid != null) {
				result.setContentID(asString(cid));
			}

			Object description = map.get("description");
			if (description != null) {
				result.setDescription(asString(description));
			}

			Object headers = map.get("headers");
			if (headers instanceof Map<?, ?> headerMap) {
				for (Entry<?, ?> entry : headerMap.entrySet()) {
					result.setHeader(asString(entry.getKey()), asString(entry.getValue()));
				}
			}

			Object data = map.get("data");
			DataHandler handler = asDataHandler(data);
			result.setDataHandler(handler);

			Object filename = map.get("filename");
			if (filename != null) {
				result.setFileName(asString(filename));
			} else if (withDefaultFileName) {
				result.setFileName(handler.getName());
			}

			Object disposition = map.get("disposition");
			if (disposition != null) {
				result.setDisposition(asString(disposition));
			} else if (map.containsKey("disposition")) {
				result.setDisposition(null);
			}

			return result;
		}

		DataHandler handler = asDataHandler(object);
		result.setDataHandler(handler);
		if (withDefaultFileName) {
			result.setFileName(handler.getName());
		}
		return result;
	}

	private static DataHandler asDataHandler(Object input) {
		return toDataHandler(input, SearchExpression::asString);
	}

	/**
	 * Converts the given input to an {@link DataHandler}.
	 * 
	 * @param input
	 *        The object to convert.
	 * @param toString
	 *        Method to create a {@link String} from the given input is neither an
	 *        {@link HTMLFragment} nor a {@link BinaryDataSource}.
	 */
	public static DataHandler toDataHandler(Object input, Function<Object, String> toString) {
		Object object;
		if (input instanceof HTMLFragment html) {
			object = new BinaryDataSource() {
				@Override
				public String getName() {
					return "content.html";
				}

				@Override
				public long getSize() {
					return -1;
				}

				@Override
				public String getContentType() {
					return "text/html; charset=utf-8";
				}

				@Override
				public void deliverTo(OutputStream out) throws IOException {
					TagWriter xml = new TagWriter(new OutputStreamWriter(out, StandardCharsets.UTF_8));
					html.write(new DummyDisplayContext().initOutputMedia(Media.PDF), xml);
					xml.flush();
				}
			};
		} else {
			object = input;
		}
		
		if (object instanceof BinaryDataSource binary) {
			return new DataHandler(new EncodingAwareDataSource() {
				@Override
				public OutputStream getOutputStream() throws IOException {
					throw new UnsupportedOperationException("Cannot write to a binary data.");
				}

				@Override
				public String getName() {
					return binary.getName();
				}

				@Override
				public InputStream getInputStream() throws IOException {
					return binary.toData().getStream();
				}

				@Override
				public String getContentType() {
					return binary.getContentType();
				}

				@Override
				public String getEncoding() {
					return EncoderTypes.BASE_64.getEncoder();
				}
			});
		}

		DataHandler result = new DataHandler(new EncodingAwareDataSource() {
			@Override
			public OutputStream getOutputStream() throws IOException {
				throw new UnsupportedOperationException("Cannot write to a binary data.");
			}

			@Override
			public String getName() {
				return "content.txt";
			}

			@Override
			public InputStream getInputStream() throws IOException {
				return new ByteArrayInputStream(toString.apply(object).getBytes(StandardCharsets.UTF_8));
			}

			@Override
			public String getContentType() {
				return TEXT_PLAIN__UTF8;
			}

			@Override
			public String getEncoding() {
				return EncoderTypes.QUOTED_PRINTABLE_ENCODER.getEncoder();
			}
		});
		return result;
	}

	private static void addRecipients(MimeMessage message, RecipientType type, List<Address> addresses)
			throws MessagingException {
		for (Address address : addresses) {
			message.addRecipient(type, address);
		}
	}

	private static List<Address> asAddresses(Object object) {
		return asCollection(object).stream().map(SendMail::asAddress).toList();
	}

	private static Address asAddress(Object object) {
		if (object instanceof Address address) {
			return address;
		}

		String email = asString(object);
		return toAddress(email);
	}

	/**
	 * Creates an {@link Address} from the given String
	 * 
	 * @param email
	 *        The email to create an {@link Address} from.
	 * @throws TopLogicException
	 *         iff email address is invalid.
	 */
	public static Address toAddress(String email) {
		try {
			return new InternetAddress(email);
		} catch (AddressException ex) {
			throw new TopLogicException(I18NConstants.ERROR_INVALID_ADDRESS__VAL_MSG
				.fill(email, ExceptionUtil.reasonKey(ex)), ex);
		}
	}

	private static String textPlain() {
		try {
			MimeType result = new MimeType("text", "plain");
			result.setParameter("charset", StandardCharsets.UTF_8.name());
			return result.toString();
		} catch (MimeTypeParseException ex) {
			return "text/plain";
		}
	}

	private interface EncodingAwareDataSource extends DataSource, EncodingAware {
	}

}
