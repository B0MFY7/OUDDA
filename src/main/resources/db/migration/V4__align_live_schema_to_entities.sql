-- نسخة MySQL: ADD COLUMN بلا IF NOT EXISTS، وALTER COLUMN TYPE صار MODIFY COLUMN.
-- V4__align_live_schema_to_entities.sql — محاذاة مخطط القاعدة الحية مع كيانات JPA
--
-- السياق: طُبِّقت الترحيلات V1–V3 على قاعدة Supabase الحية «oudda-java» عبر نسخ ولصق
-- من المتصفح، ووصل محتوى خاطئ مرتين (أعمدة من مخطط Laravel القديم بدل أعمدة V1)،
-- فرفض تحقق Hibernate (ddl-auto=validate) الإقلاع: «missing column [description]
-- in table [activity_logs]» ثم أعمدة أخرى ناقصة. ملف V1 نفسه في المستودع صحيح
-- تماماً ويطابق الكيانات؛ الخطأ كان في المحتوى المنسوخ لا في الملف.
--
-- هذا الترحيل يضيف كل عمود تتطلبه الكيانات وهو غائب في الجداول الحية، بأنواع مطابقة
-- لـ V1 تماماً، دون حذف أي عمود زائد (الأعمدة الزائدة يتجاهلها تحقق Hibernate).
-- كل الإضافات بصيغة ADD COLUMN فهي آمنة أيضاً على مخطط صحيح
-- (تُتخطى كلها)، وتغيير نوع request_date آمن كذلك (DATE أصلاً في المخطط الصحيح).
-- يُطبِّقه Flyway تلقائياً عند أول إقلاع بعد النشر (baseline عند V1 ثم V2 وV3 ثم V4).
-- لا تُحرَّر ملفات V1–V3 أبداً؛ الإصلاح دائماً بترحيل جديد.
--
-- المصدر: مقارنة تفريغ الأعمدة الحية (227 صفاً، 22 جدولاً، 2026-12-06) مع
-- الكيانات في src/main/java/com/oudda/model/ ومع V1 — 74 عموداً ناقصاً + إصلاح نوع واحد.

-- asset_categories: parent_id وstatus وdeleted_at وversion
ALTER TABLE asset_categories
    ADD COLUMN parent_id BIGINT REFERENCES asset_categories (id),
    ADD COLUMN status VARCHAR(30) NOT NULL DEFAULT 'active',
    ADD COLUMN deleted_at TIMESTAMP,
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

-- asset_history: event_type وevent_at وreference_* وuser_id وold/new_values وversion
ALTER TABLE asset_history
    ADD COLUMN event_type VARCHAR(100) NOT NULL,
    ADD COLUMN event_at TIMESTAMP,
    ADD COLUMN reference_type VARCHAR(100),
    ADD COLUMN reference_id BIGINT,
    ADD COLUMN user_id BIGINT REFERENCES users (id),
    ADD COLUMN old_values TEXT,
    ADD COLUMN new_values TEXT,
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

-- asset_inspections: روابط الفحص وinspection_type وcondition_status وinspected_at
ALTER TABLE asset_inspections
    ADD COLUMN inspected_by BIGINT REFERENCES users (id),
    ADD COLUMN borrowing_record_id BIGINT REFERENCES borrowing_records (id),
    ADD COLUMN maintenance_request_id BIGINT REFERENCES maintenance_requests (id),
    ADD COLUMN inspection_type VARCHAR(30) DEFAULT 'ROUTINE',
    ADD COLUMN condition_status VARCHAR(30),
    ADD COLUMN inspected_at TIMESTAMP;

-- asset_inventories: name وlocation_id وstart/end_date وresponsible_id وresults
ALTER TABLE asset_inventories
    ADD COLUMN name VARCHAR(255) NOT NULL,
    ADD COLUMN location_id BIGINT REFERENCES asset_locations (id),
    ADD COLUMN start_date DATE,
    ADD COLUMN end_date DATE,
    ADD COLUMN responsible_id BIGINT REFERENCES users (id),
    ADD COLUMN results TEXT;

-- asset_inventory_items: result وdeleted_at وversion
ALTER TABLE asset_inventory_items
    ADD COLUMN result VARCHAR(30) NOT NULL,
    ADD COLUMN deleted_at TIMESTAMP,
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

-- asset_locations: description وstatus وdeleted_at وversion
ALTER TABLE asset_locations
    ADD COLUMN description TEXT,
    ADD COLUMN status VARCHAR(30) NOT NULL DEFAULT 'active',
    ADD COLUMN deleted_at TIMESTAMP,
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

-- assets: created_by وasset_tag وpurchase_cost وcurrency وcondition_status وqr_code وimage_path وnotes
ALTER TABLE assets
    ADD COLUMN created_by BIGINT REFERENCES users (id),
    ADD COLUMN asset_tag VARCHAR(100) NOT NULL UNIQUE,
    ADD COLUMN purchase_cost NUMERIC(12, 2),
    ADD COLUMN currency VARCHAR(3),
    ADD COLUMN condition_status VARCHAR(30) DEFAULT 'GOOD',
    ADD COLUMN qr_code VARCHAR(255) UNIQUE,
    ADD COLUMN image_path VARCHAR(500),
    ADD COLUMN notes TEXT;

-- attachments: attachable_* وstorage_path وdeleted_at وversion
ALTER TABLE attachments
    ADD COLUMN attachable_type VARCHAR(100) NOT NULL,
    ADD COLUMN attachable_id BIGINT NOT NULL,
    ADD COLUMN storage_path VARCHAR(500),
    ADD COLUMN deleted_at TIMESTAMP,
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

-- borrowing_records: request_id وborrower_id وissued_by وdue_at وcheckout_condition وstatus وnotes
ALTER TABLE borrowing_records
    ADD COLUMN request_id BIGINT UNIQUE REFERENCES borrowing_requests (id),
    ADD COLUMN borrower_id BIGINT NOT NULL REFERENCES users (id),
    ADD COLUMN issued_by BIGINT REFERENCES users (id),
    ADD COLUMN due_at TIMESTAMP,
    ADD COLUMN checkout_condition VARCHAR(50),
    ADD COLUMN status VARCHAR(30) NOT NULL DEFAULT 'ACTIVE',
    ADD COLUMN notes TEXT;

-- borrowing_requests: approved_by وstart/due_date وnotes وdecided_at
ALTER TABLE borrowing_requests
    ADD COLUMN approved_by BIGINT REFERENCES users (id),
    ADD COLUMN start_date DATE,
    ADD COLUMN due_date DATE,
    ADD COLUMN notes TEXT,
    ADD COLUMN decided_at TIMESTAMP;

-- borrowing_requests.request_date: حياً TIMESTAMP والكيان يتطلب DATE (V1: DATE)
ALTER TABLE borrowing_requests MODIFY COLUMN request_date DATE;

-- maintenance_records: technician_id وaction_taken وparts_used وcurrency وstarted/completed_at وresult وfinal_condition وnotes
ALTER TABLE maintenance_records
    ADD COLUMN technician_id BIGINT REFERENCES users (id),
    ADD COLUMN action_taken TEXT,
    ADD COLUMN parts_used TEXT,
    ADD COLUMN currency VARCHAR(3),
    ADD COLUMN started_at TIMESTAMP,
    ADD COLUMN completed_at TIMESTAMP,
    ADD COLUMN result TEXT,
    ADD COLUMN final_condition VARCHAR(50),
    ADD COLUMN notes TEXT;

-- maintenance_requests: reported_by وissue_type وreported_at
ALTER TABLE maintenance_requests
    ADD COLUMN reported_by BIGINT REFERENCES users (id),
    ADD COLUMN issue_type VARCHAR(100),
    ADD COLUMN reported_at TIMESTAMP;

-- notifications: data وrelated_* وread_at وversion
ALTER TABLE notifications
    ADD COLUMN data TEXT,
    ADD COLUMN related_type VARCHAR(100),
    ADD COLUMN related_id BIGINT,
    ADD COLUMN read_at TIMESTAMP,
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

-- system_settings: version
ALTER TABLE system_settings
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0;

-- الجداول المطابقة أصلاً (لا إضافة): activity_logs وaudit_notes وborrowing_extensions
-- وpermissions وroles وusers وpermission_role وrole_user (جدولا الربط بلا كيان).
