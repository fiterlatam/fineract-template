/**
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership. The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.apache.fineract.infrastructure.documentmanagement.service;

import java.util.Locale;
import java.util.Set;
import org.apache.fineract.useradministration.domain.AppUser;

/**
 * E1-18/E1-19: en los documentos de precalificación y PAE solo quien cargó el documento puede eliminarlo. Quien tenga
 * DELETE_DOCUMENT (o ALL_FUNCTIONS) puede eliminar cualquiera, incluidos los cargados antes de registrar al autor
 * (createdby_id NULL). Los demás documentos del sistema mantienen el comportamiento original.
 */
public final class DocumentDeletePolicy {

    public static final Set<String> OWNER_RESTRICTED_ENTITIES = Set.of("prequalifications", "paeloandocs", "paeloandrafts",
            "loanapplicationdraft");

    private DocumentDeletePolicy() {}

    public static boolean isOwnerRestricted(final String parentEntityType) {
        return parentEntityType != null && OWNER_RESTRICTED_ENTITIES.contains(parentEntityType.toLowerCase(Locale.ROOT));
    }

    public static boolean canDelete(final String parentEntityType, final Long createdById, final AppUser user) {
        if (!isOwnerRestricted(parentEntityType)) {
            return true;
        }
        if (user == null) {
            return false;
        }
        if (user.hasAnyPermission("ALL_FUNCTIONS", "DELETE_DOCUMENT")) {
            return true;
        }
        return createdById != null && createdById.equals(user.getId());
    }
}
