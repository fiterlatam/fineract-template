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
package org.apache.fineract.infrastructure.documentmanagement.data;

import java.time.LocalDate;
import java.time.LocalDateTime;
import org.apache.fineract.infrastructure.documentmanagement.domain.StorageType;

/**
 * Immutable data object representing a user document being managed on the platform.
 */
public class DocumentData {

    private final Long id;
    private final String parentEntityType;
    private final Long parentEntityId;
    private final String name;
    private final String fileName;
    private final Long size;
    private final String type;
    private final String location;
    private final String description;
    private final Integer storageType;
    private final String documentType;
    private final String documentPurpose;
    // Valores guardados tal cual en m_document (sin traducir a code value). En documentos PAE:
    // documentTypeId = id de la categoría de garantía y guaranteeNo = número de garantía (1, 2, …)
    private final String documentTypeId;
    private final String guaranteeNo;
    private final LocalDate dateCreated;
    private final String documentMetaData;
    // E1-18/E1-19: usuario que cargó el documento y si el usuario actual puede eliminarlo
    private Long createdById;
    private Boolean canDelete;

    public DocumentData(final Long id, final String parentEntityType, final Long parentEntityId, final String name, final String fileName,
            final Long size, final String type, final String description, final String location, final Integer storageType,
            final String documentType, final String documentPurpose, LocalDateTime dateCreated, String documentMetaData) {
        this(id, parentEntityType, parentEntityId, name, fileName, size, type, description, location, storageType, documentType,
                documentPurpose, dateCreated, documentMetaData, null, null);
    }

    public DocumentData(final Long id, final String parentEntityType, final Long parentEntityId, final String name, final String fileName,
            final Long size, final String type, final String description, final String location, final Integer storageType,
            final String documentType, final String documentPurpose, LocalDateTime dateCreated, String documentMetaData,
            final String documentTypeId, final String guaranteeNo) {
        this.id = id;
        this.parentEntityType = parentEntityType;
        this.parentEntityId = parentEntityId;
        this.name = name;
        this.fileName = fileName;
        this.size = size;
        this.type = type;
        this.description = description;
        this.location = location;
        this.storageType = storageType;
        this.documentType = documentType;
        this.documentPurpose = documentPurpose;
        this.documentMetaData = documentMetaData;
        this.documentTypeId = documentTypeId;
        this.guaranteeNo = guaranteeNo;
        this.dateCreated = dateCreated != null ? dateCreated.toLocalDate() : null;
    }

    public String contentType() {
        return this.type;
    }

    public String fileName() {
        return this.fileName;
    }

    public String fileLocation() {
        return this.location;
    }

    public StorageType storageType() {
        return StorageType.fromInt(this.storageType);
    }

    public String getParentEntityType() {
        return this.parentEntityType;
    }

    public Long getParentEntityId() {
        return this.parentEntityId;
    }

    public Long getId() {
        return this.id;
    }

    public String getName() {
        return this.name;
    }

    public String getDescription() {
        return this.description;
    }

    public Long getSize() {
        return this.size;
    }

    public Long getCreatedById() {
        return this.createdById;
    }

    public void setCreatedById(final Long createdById) {
        this.createdById = createdById;
    }

    public void setCanDelete(final Boolean canDelete) {
        this.canDelete = canDelete;
    }
}
