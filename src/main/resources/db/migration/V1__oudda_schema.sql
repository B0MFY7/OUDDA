-- نسخة MySQL: IDENTITY من PostgreSQL صار AUTO_INCREMENT، وCREATE INDEX بلا IF NOT EXISTS (لا تدعمها MySQL).
-- V1__oudda_schema.sql — مخطط عُدّة (OUDDA) الكامل — Java/Spring Boot
-- المرجع: SRS حزمة Zeref Tools 17 نوفمبر 2026 (الكيانات DR-001…DR-016)
-- والجداول الـ23 في Supabase مشروع o udda-db (ملفا SQL المحليان 23 نوفمبر 2026)
-- + ترحيل المحاذاة في مستودع Laravel (4 ديسمبر: role_user وattachments وasset_inventories
--   وasset_inventory_items وsystem_settings وdeleted_at).
--
-- فروق موثقة عن جداول Supabase الحالية (لا تخمين):
--  1. قيم التعدادات بأحرف كبيرة (AVAILABLE لا available) لأن JPA يخزن أسماء الـenum كما هي.
--  2. عمود version BIGINT في كل جدول يرث BaseEntity — قفل تفاؤلي (NFR-056)؛ غير موجود في Supabase.
--  3. أعمدة old_values/new_values/data من نوع TEXT هنا (لا jsonb كما في Supabase) — تُخزن نص JSON.
--  4. جداول بنية Laravel الثمانية (cache, cache_locks, jobs, job_batches, failed_jobs,
--     migrations, password_reset_tokens, sessions) لم تُعَد إنشاؤها — لا معنى لها في Java.
--  5. عمودا users.email_verified_at وusers.remember_token أُبقيا كإرث غير مربوط بكود Java.
--  6. عمود users.role_id الأحادي أُبقي كإرث؛ العلاقة المعتمدة هي role_user كثير-إلى-كثير (DR-017).
--  7. asset_inspections يربط أيضاً maintenance_request_id (فحص بعد صيانة — DR-008).
--  8. asset_categories.parent_id وasset_locations.status وassets.image_path/notes/currency
--     وborrowing_requests.decided_at/rejection_reason وmaintenance_requests.issue_type
--     وmaintenance_records.result/final_condition/currency وasset_history.reference_*
--     وnotifications.related_* وactivity_logs.result — كلها من DR-001…DR-016 وكانت ناقصة في ملفات SQL القديمة.

CREATE TABLE IF NOT EXISTS roles (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(100) NOT NULL UNIQUE,
    description TEXT,
    deleted_at TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP
);

CREATE TABLE IF NOT EXISTS permissions (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(100) NOT NULL UNIQUE,
    description TEXT,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP
);

CREATE TABLE IF NOT EXISTS permission_role (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    role_id BIGINT NOT NULL REFERENCES roles (id),
    permission_id BIGINT NOT NULL REFERENCES permissions (id),
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP,
    CONSTRAINT uq_permission_role UNIQUE (role_id, permission_id)
);

CREATE TABLE IF NOT EXISTS users (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    role_id BIGINT REFERENCES roles (id),
    name VARCHAR(255) NOT NULL,
    username VARCHAR(100) UNIQUE,
    email VARCHAR(255) NOT NULL UNIQUE,
    email_verified_at TIMESTAMP,
    phone VARCHAR(30),
    password VARCHAR(255) NOT NULL,
    remember_token VARCHAR(100),
    account_status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    last_login_at TIMESTAMP,
    deleted_at TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP
);

CREATE TABLE IF NOT EXISTS role_user (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users (id),
    role_id BIGINT NOT NULL REFERENCES roles (id),
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP,
    CONSTRAINT uq_role_user UNIQUE (user_id, role_id)
);

CREATE TABLE IF NOT EXISTS asset_categories (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(150) NOT NULL UNIQUE,
    description TEXT,
    parent_id BIGINT REFERENCES asset_categories (id),
    status VARCHAR(30) NOT NULL DEFAULT 'active',
    deleted_at TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP
);

CREATE TABLE IF NOT EXISTS asset_locations (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(150) NOT NULL,
    building VARCHAR(150),
    floor VARCHAR(100),
    room VARCHAR(100),
    description TEXT,
    status VARCHAR(30) NOT NULL DEFAULT 'active',
    deleted_at TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP
);

CREATE TABLE IF NOT EXISTS assets (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    category_id BIGINT NOT NULL REFERENCES asset_categories (id),
    location_id BIGINT REFERENCES asset_locations (id),
    created_by BIGINT REFERENCES users (id),
    asset_tag VARCHAR(100) NOT NULL UNIQUE,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    serial_number VARCHAR(150) UNIQUE,
    model VARCHAR(150),
    manufacturer VARCHAR(150),
    purchase_date DATE,
    purchase_cost NUMERIC(12, 2),
    currency VARCHAR(3),
    status VARCHAR(30) NOT NULL DEFAULT 'AVAILABLE'
        CHECK (status IN ('AVAILABLE', 'BORROWED', 'MAINTENANCE', 'DAMAGED', 'RETIRED')),
    condition_status VARCHAR(30) DEFAULT 'GOOD'
        CHECK (condition_status IN ('EXCELLENT', 'GOOD', 'FAIR', 'POOR', 'DAMAGED')),
    qr_code VARCHAR(255) UNIQUE,
    image_path VARCHAR(500),
    notes TEXT,
    deleted_at TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP
);

CREATE TABLE IF NOT EXISTS borrowing_requests (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    asset_id BIGINT NOT NULL REFERENCES assets (id),
    user_id BIGINT NOT NULL REFERENCES users (id),
    approved_by BIGINT REFERENCES users (id),
    request_date DATE,
    start_date DATE,
    due_date DATE,
    purpose TEXT,
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
    notes TEXT,
    decided_at TIMESTAMP,
    rejection_reason TEXT,
    deleted_at TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP
);

CREATE TABLE IF NOT EXISTS borrowing_records (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    request_id BIGINT UNIQUE REFERENCES borrowing_requests (id),
    asset_id BIGINT NOT NULL REFERENCES assets (id),
    borrower_id BIGINT NOT NULL REFERENCES users (id),
    issued_by BIGINT REFERENCES users (id),
    received_by BIGINT REFERENCES users (id),
    borrowed_at TIMESTAMP,
    due_at TIMESTAMP,
    returned_at TIMESTAMP,
    checkout_condition VARCHAR(50),
    return_condition VARCHAR(50),
    status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE'
        CHECK (status IN ('ACTIVE', 'RETURNED', 'OVERDUE')),
    notes TEXT,
    deleted_at TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP
);

CREATE TABLE IF NOT EXISTS maintenance_requests (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    asset_id BIGINT NOT NULL REFERENCES assets (id),
    reported_by BIGINT REFERENCES users (id),
    assigned_to BIGINT REFERENCES users (id),
    title VARCHAR(255),
    description TEXT,
    issue_type VARCHAR(100),
    priority VARCHAR(20) DEFAULT 'MEDIUM'
        CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'URGENT')),
    status VARCHAR(30) NOT NULL DEFAULT 'OPEN'
        CHECK (status IN ('OPEN', 'ASSIGNED', 'IN_PROGRESS', 'COMPLETED', 'REJECTED')),
    reported_at TIMESTAMP,
    completed_at TIMESTAMP,
    deleted_at TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP
);

CREATE TABLE IF NOT EXISTS asset_inspections (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    asset_id BIGINT NOT NULL REFERENCES assets (id),
    inspected_by BIGINT REFERENCES users (id),
    borrowing_record_id BIGINT REFERENCES borrowing_records (id),
    maintenance_request_id BIGINT REFERENCES maintenance_requests (id),
    inspection_type VARCHAR(30) DEFAULT 'ROUTINE'
        CHECK (inspection_type IN ('CHECKOUT', 'RETURN', 'ROUTINE', 'POST_MAINTENANCE', 'DAMAGE')),
    condition_status VARCHAR(30),
    notes TEXT,
    inspected_at TIMESTAMP,
    deleted_at TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP
);

CREATE TABLE IF NOT EXISTS maintenance_records (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    maintenance_request_id BIGINT NOT NULL REFERENCES maintenance_requests (id),
    asset_id BIGINT NOT NULL REFERENCES assets (id),
    technician_id BIGINT REFERENCES users (id),
    action_taken TEXT,
    parts_used TEXT,
    cost NUMERIC(12, 2),
    currency VARCHAR(3),
    started_at TIMESTAMP,
    completed_at TIMESTAMP,
    result TEXT,
    final_condition VARCHAR(50),
    notes TEXT,
    deleted_at TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP
);

CREATE TABLE IF NOT EXISTS asset_history (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    asset_id BIGINT NOT NULL REFERENCES assets (id),
    user_id BIGINT REFERENCES users (id),
    event_type VARCHAR(100) NOT NULL,
    description TEXT,
    old_values TEXT,
    new_values TEXT,
    reference_type VARCHAR(100),
    reference_id BIGINT,
    event_at TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP
);

CREATE TABLE IF NOT EXISTS notifications (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users (id),
    title VARCHAR(255) NOT NULL,
    message TEXT,
    type VARCHAR(100),
    data TEXT,
    related_type VARCHAR(100),
    related_id BIGINT,
    read_at TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP
);

CREATE TABLE IF NOT EXISTS activity_logs (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT REFERENCES users (id),
    action VARCHAR(255) NOT NULL,
    entity_type VARCHAR(100),
    entity_id BIGINT,
    description TEXT,
    old_values TEXT,
    new_values TEXT,
    result VARCHAR(50),
    ip_address VARCHAR(45),
    user_agent VARCHAR(500),
    created_at TIMESTAMP NOT NULL
);

CREATE TABLE IF NOT EXISTS attachments (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    attachable_type VARCHAR(100) NOT NULL,
    attachable_id BIGINT NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    file_type VARCHAR(100),
    file_size BIGINT,
    storage_path VARCHAR(500),
    uploaded_by BIGINT REFERENCES users (id),
    deleted_at TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP
);
CREATE INDEX idx_attachments_owner ON attachments (attachable_type, attachable_id);

CREATE TABLE IF NOT EXISTS asset_inventories (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    location_id BIGINT REFERENCES asset_locations (id),
    start_date DATE,
    end_date DATE,
    responsible_id BIGINT REFERENCES users (id),
    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT'
        CHECK (status IN ('DRAFT', 'IN_PROGRESS', 'COMPLETED', 'APPROVED')),
    notes TEXT,
    results TEXT,
    deleted_at TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP
);

CREATE TABLE IF NOT EXISTS asset_inventory_items (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    inventory_id BIGINT NOT NULL REFERENCES asset_inventories (id),
    asset_id BIGINT REFERENCES assets (id),
    result VARCHAR(30) NOT NULL
        CHECK (result IN ('FOUND', 'MISSING', 'DISCOVERED')),
    notes TEXT,
    deleted_at TIMESTAMP,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP
);
CREATE INDEX idx_inventory_items_inventory ON asset_inventory_items (inventory_id);

CREATE TABLE IF NOT EXISTS system_settings (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    setting_key VARCHAR(150) NOT NULL UNIQUE,
    setting_value TEXT,
    description TEXT,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP NOT NULL,
    updated_at TIMESTAMP
);

-- فهارس البحث والربط (DR-045)
CREATE INDEX idx_assets_status ON assets (status);
CREATE INDEX idx_assets_category ON assets (category_id);
CREATE INDEX idx_assets_location ON assets (location_id);
CREATE INDEX idx_borrowing_requests_asset ON borrowing_requests (asset_id);
CREATE INDEX idx_borrowing_requests_status ON borrowing_requests (status);
CREATE INDEX idx_borrowing_records_asset ON borrowing_records (asset_id);
CREATE INDEX idx_borrowing_records_borrower ON borrowing_records (borrower_id);
CREATE INDEX idx_maintenance_requests_asset ON maintenance_requests (asset_id);
CREATE INDEX idx_asset_history_asset ON asset_history (asset_id);
CREATE INDEX idx_notifications_user ON notifications (user_id);
CREATE INDEX idx_activity_logs_user ON activity_logs (user_id);
