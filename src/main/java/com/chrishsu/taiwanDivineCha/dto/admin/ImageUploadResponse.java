package com.chrishsu.taiwanDivineCha.dto.admin;

/** POST /api/admin/products/images 的回應：{"url": "/uploads/products/<uuid>.<ext>"}。 */
public record ImageUploadResponse(String url) {
}
