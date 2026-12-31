#!/bin/sh
# SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
#
# SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
#
# Creates the Trac environment of the image: the components alpha and beta beside the default ones,
# and two users in /trac/htpasswd (SHA-1 entries, which tracd checks for basic authentication):
#   editor / editor-password - XML_RPC and the ticket permissions,
#   viewer / viewer-password - XML_RPC and TICKET_VIEW only, who may read but not write tickets.
# Neither the anonymous nor the authenticated user keeps a permission of their own, so every right
# is one of these users.
set -e
ENV=/trac/env
mkdir -p /trac
trac-admin "$ENV" initenv test sqlite:db/trac.db
trac-admin "$ENV" config set components 'tracrpc.*' enabled
trac-admin "$ENV" component add alpha editor
trac-admin "$ENV" component add beta editor
trac-admin "$ENV" permission remove anonymous '*'
trac-admin "$ENV" permission remove authenticated '*'
trac-admin "$ENV" permission add editor XML_RPC TICKET_VIEW TICKET_CREATE TICKET_APPEND TICKET_CHGPROP TICKET_MODIFY
trac-admin "$ENV" permission add viewer XML_RPC TICKET_VIEW
python3 - <<'PY'
import base64, hashlib
users = {"editor": "editor-password", "viewer": "viewer-password"}
with open("/trac/htpasswd", "w") as out:
    for user, password in users.items():
        digest = base64.b64encode(hashlib.sha1(password.encode()).digest()).decode()
        out.write(user + ":{SHA}" + digest + "\n")
PY
