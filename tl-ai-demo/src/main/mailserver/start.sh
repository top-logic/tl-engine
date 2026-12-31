#!/bin/bash

# SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
# SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0

# A mail server for the demo with sample mails (section "Mails" of the README). It keeps everything in
# memory, listens on this machine only, and sends no mail to anybody else.
#
# Accounts, each with the address as user name and the password "demo":
#   anna@example.com, events@example.com
#
# Ports: IMAP in the variable tl_mailbox_imap_port (3143), SMTP in tl_mailbox_smtp_port (3025). Port 3180
# shows the state of the server.

set -e

VERSION=2.1.8
MODULE=$(realpath "$(dirname "$0")/../../..")
TARGET="$MODULE/target/mailserver"
JAR="$TARGET/greenmail-standalone-$VERSION.jar"

if [ ! -f "$JAR" ]; then
	(cd "$MODULE/.." && mvn -B -q -N dependency:copy \
		-Dartifact="com.icegreen:greenmail-standalone:$VERSION" -DoutputDirectory="$TARGET")
fi

exec java \
	-Dgreenmail.hostname=127.0.0.1 \
	-Dgreenmail.imap.port="${tl_mailbox_imap_port:-3143}" \
	-Dgreenmail.smtp.port="${tl_mailbox_smtp_port:-3025}" \
	-Dgreenmail.api.hostname=127.0.0.1 \
	-Dgreenmail.api.port=3180 \
	-Dgreenmail.users=anna:demo@example.com,events:demo@example.com \
	-Dgreenmail.users.login=email \
	-Dgreenmail.preload.dir="$MODULE/src/main/mailserver/mails" \
	-jar "$JAR"
