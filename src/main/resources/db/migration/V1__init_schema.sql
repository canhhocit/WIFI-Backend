-- ============================================================================
-- V1__init_schema.sql (Consolidated Schema from V1..V48, UUID-native)
-- Generated cleanly from live PostgreSQL 16 schema on 2026-12-05
-- Includes: UUID tables, V46 partial indexes, V47 autovacuum tuning,
--           and essential reference seeds (RBAC, 114 Hai Phong units, settings).
-- ============================================================================

CREATE EXTENSION IF NOT EXISTS pgcrypto;

--
-- PostgreSQL database dump
--


-- Dumped from database version 16.15 (Ubuntu 16.15-0ubuntu0.24.04.1)
-- Dumped by pg_dump version 16.15 (Ubuntu 16.15-0ubuntu0.24.04.1)




--
-- Name: access_logs_retention; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.access_logs_retention (
    session_token character varying(100),
    client_mac character varying(17) NOT NULL,
    client_ip character varying(45) NOT NULL,
    location_name character varying(150),
    phone_number character varying(20),
    authenticated_at timestamp with time zone NOT NULL,
    disconnected_at timestamp with time zone,
    duration_seconds bigint DEFAULT 0,
    bytes_in bigint DEFAULT 0,
    bytes_out bigint DEFAULT 0,
    termination_reason character varying(50) DEFAULT 'USER_LOGOUT'::character varying,
    retained_until timestamp with time zone NOT NULL,
    created_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP,
    id uuid NOT NULL,
    session_id uuid,
    location_id uuid
)
WITH (autovacuum_vacuum_scale_factor='0.02', autovacuum_analyze_scale_factor='0.01');


--
-- Name: admin_users; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.admin_users (
    username character varying(50) NOT NULL,
    password_hash character varying(255) NOT NULL,
    email character varying(100) NOT NULL,
    full_name character varying(100) NOT NULL,
    role character varying(30) DEFAULT 'ROLE_ADMIN'::character varying NOT NULL,
    enabled boolean DEFAULT true NOT NULL,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    phone_number character varying(20),
    failed_login_attempts integer DEFAULT 0 NOT NULL,
    locked_until timestamp with time zone,
    must_change_password boolean DEFAULT false NOT NULL,
    id uuid NOT NULL,
    admin_unit_id uuid
);


--
-- Name: administrative_units; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.administrative_units (
    code character varying(50) NOT NULL,
    name character varying(100) NOT NULL,
    level integer NOT NULL,
    path character varying(255) NOT NULL,
    status character varying(20) DEFAULT 'ACTIVE'::character varying NOT NULL,
    notes character varying(255),
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    id uuid NOT NULL,
    parent_id uuid,
    merged_to_id uuid
);


--
-- Name: alert_rules; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.alert_rules (
    rule_name character varying(100) NOT NULL,
    metric_type character varying(50) NOT NULL,
    threshold_value double precision NOT NULL,
    severity character varying(20) DEFAULT 'MAJOR'::character varying NOT NULL,
    notification_channel character varying(50) DEFAULT 'TELEGRAM'::character varying NOT NULL,
    target_channel_id character varying(255),
    is_enabled boolean DEFAULT true NOT NULL,
    created_at timestamp with time zone NOT NULL,
    id uuid NOT NULL
);


--
-- Name: audit_events; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.audit_events (
    action character varying(50) NOT NULL,
    actor_username character varying(50) NOT NULL,
    client_ip character varying(45),
    target_type character varying(50),
    target_id character varying(100),
    details text,
    created_at timestamp with time zone NOT NULL,
    id uuid NOT NULL
)
WITH (autovacuum_vacuum_scale_factor='0.02', autovacuum_analyze_scale_factor='0.01');


--
-- Name: campaign_approvals; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.campaign_approvals (
    action character varying(50) NOT NULL,
    actor character varying(100) NOT NULL,
    comment text,
    created_at timestamp with time zone NOT NULL,
    id uuid NOT NULL,
    campaign_id uuid
);


--
-- Name: campaigns; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.campaigns (
    title character varying(255) NOT NULL,
    description text,
    banner_url character varying(500),
    video_url character varying(500),
    action_url character varying(500),
    priority integer DEFAULT 1 NOT NULL,
    start_time timestamp with time zone NOT NULL,
    end_time timestamp with time zone NOT NULL,
    status character varying(50) DEFAULT 'DRAFT'::character varying NOT NULL,
    created_by character varying(100),
    approved_by character varying(100),
    approved_at timestamp with time zone,
    reject_reason text,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    gallery_urls text,
    id uuid NOT NULL,
    target_admin_unit_id uuid,
    target_location_id uuid
);


--
-- Name: citizen_issue_reports; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.citizen_issue_reports (
    client_mac character varying(50),
    client_ip character varying(50),
    phone_number character varying(30),
    reporter_name character varying(100),
    issue_type character varying(50) NOT NULL,
    description text,
    status character varying(30) DEFAULT 'PENDING'::character varying NOT NULL,
    created_at timestamp with time zone NOT NULL,
    id uuid NOT NULL,
    location_id uuid,
    incident_ticket_id uuid
);


--
-- Name: daily_location_session_stats; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.daily_location_session_stats (
    stat_date date NOT NULL,
    status character varying(20) NOT NULL,
    session_count bigint DEFAULT 0 NOT NULL,
    total_bytes bigint DEFAULT 0 NOT NULL,
    archived_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    id uuid NOT NULL,
    location_id uuid
);


--
-- Name: device_swap_logs; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.device_swap_logs (
    old_serial_number character varying(100),
    new_serial_number character varying(100) NOT NULL,
    old_mac_address character varying(17),
    new_mac_address character varying(17) NOT NULL,
    swap_reason character varying(255) NOT NULL,
    swapped_by character varying(50) NOT NULL,
    swapped_at timestamp with time zone NOT NULL,
    id uuid NOT NULL,
    location_id uuid,
    old_device_id uuid,
    new_device_id uuid
);


--
-- Name: device_telemetry_metrics; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.device_telemetry_metrics (
    cpu_usage_percent double precision,
    memory_usage_percent double precision,
    active_client_count integer DEFAULT 0,
    rx_bytes_sec bigint DEFAULT 0,
    tx_bytes_sec bigint DEFAULT 0,
    ping_latency_ms integer DEFAULT 0,
    packet_loss_percent double precision DEFAULT 0.0,
    recorded_at timestamp with time zone NOT NULL,
    id uuid NOT NULL,
    device_id uuid,
    location_id uuid
);


--
-- Name: devices; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.devices (
    mac_address character varying(17) NOT NULL,
    ip_address character varying(45),
    hostname character varying(100),
    user_agent text,
    os_type character varying(50),
    first_seen_at timestamp with time zone NOT NULL,
    last_seen_at timestamp with time zone NOT NULL,
    is_blocked boolean DEFAULT false NOT NULL,
    id uuid NOT NULL
);


--
-- Name: dns_domain_rules; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.dns_domain_rules (
    domain_name character varying(255) NOT NULL,
    rule_type character varying(20) NOT NULL,
    category character varying(100),
    description character varying(255),
    active boolean DEFAULT true NOT NULL,
    created_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP,
    id uuid NOT NULL
);


--
-- Name: gateway_transactions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.gateway_transactions (
    operation character varying(20) NOT NULL,
    adapter_type character varying(20) NOT NULL,
    is_simulated boolean DEFAULT true NOT NULL,
    success boolean NOT NULL,
    status_code integer,
    error_message text,
    raw_response text,
    execution_time_ms bigint,
    created_at timestamp with time zone NOT NULL,
    id uuid NOT NULL,
    session_id uuid
);


--
-- Name: government_report_history; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.government_report_history (
    report_code character varying(64) NOT NULL,
    title character varying(255) NOT NULL,
    period character varying(32) NOT NULL,
    total_locations integer DEFAULT 1584,
    online_locations integer DEFAULT 0,
    sla_percentage double precision DEFAULT 0.0,
    total_sessions bigint DEFAULT 0,
    total_data_gb double precision DEFAULT 0.0,
    export_format character varying(16) DEFAULT 'PDF'::character varying NOT NULL,
    status character varying(32) DEFAULT 'SUBMITTED'::character varying NOT NULL,
    submitted_by character varying(100),
    submitted_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP,
    recipient_agency character varying(255) DEFAULT 'UBND TP Hải Phòng & Sở TT&TT'::character varying,
    notes text,
    created_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP,
    id uuid NOT NULL
);


--
-- Name: guest_sessions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.guest_sessions (
    session_token character varying(64) NOT NULL,
    mac_address character varying(17) NOT NULL,
    ip_address character varying(45) NOT NULL,
    guest_name character varying(100),
    guest_contact character varying(100),
    consent_given boolean DEFAULT true NOT NULL,
    consent_timestamp timestamp with time zone NOT NULL,
    status character varying(20) NOT NULL,
    authorized_at timestamp with time zone,
    expires_at timestamp with time zone,
    revoked_at timestamp with time zone,
    revoked_by character varying(50),
    revoke_reason character varying(255),
    failure_reason character varying(255),
    gateway_reference character varying(100),
    bytes_downloaded bigint DEFAULT 0,
    bytes_uploaded bigint DEFAULT 0,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    id uuid NOT NULL,
    location_id uuid,
    device_id uuid
)
WITH (autovacuum_vacuum_scale_factor='0.02', autovacuum_analyze_scale_factor='0.01');


--
-- Name: incident_tickets; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.incident_tickets (
    ticket_code character varying(50) NOT NULL,
    incident_type character varying(50) NOT NULL,
    severity character varying(20) DEFAULT 'MAJOR'::character varying NOT NULL,
    status character varying(30) DEFAULT 'NEW'::character varying NOT NULL,
    title character varying(255) NOT NULL,
    description text,
    assigned_to character varying(100),
    sla_deadline timestamp with time zone NOT NULL,
    resolved_at timestamp with time zone,
    resolution_notes text,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    assigned_group character varying(150),
    id uuid NOT NULL,
    location_id uuid,
    device_id uuid
);


--
-- Name: incident_updates; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.incident_updates (
    actor character varying(100) NOT NULL,
    action character varying(50) NOT NULL,
    notes text,
    created_at timestamp with time zone NOT NULL,
    id uuid NOT NULL,
    ticket_id uuid
);


--
-- Name: location_group_members; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.location_group_members (
    created_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP,
    location_id uuid,
    group_id uuid
);


--
-- Name: location_groups; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.location_groups (
    name character varying(100) NOT NULL,
    code character varying(50) NOT NULL,
    description character varying(255),
    color character varying(20) DEFAULT '#0284c7'::character varying,
    created_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP,
    updated_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP,
    id uuid NOT NULL
);


--
-- Name: log_archive_batches; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.log_archive_batches (
    archive_type character varying(40) NOT NULL,
    period_key character varying(40) NOT NULL,
    cutoff_at timestamp with time zone NOT NULL,
    window_start timestamp with time zone,
    window_end timestamp with time zone,
    record_count bigint DEFAULT 0 NOT NULL,
    zip_size_bytes bigint DEFAULT 0 NOT NULL,
    storage_type character varying(20) NOT NULL,
    bucket_name character varying(100),
    object_key character varying(255) NOT NULL,
    checksum_sha256 character varying(64),
    retained_until timestamp with time zone NOT NULL,
    status character varying(30) DEFAULT 'COMPLETED'::character varying NOT NULL,
    triggered_by character varying(50) DEFAULT 'SCHEDULER'::character varying NOT NULL,
    created_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP NOT NULL,
    purged_at timestamp with time zone,
    id uuid NOT NULL
);


--
-- Name: mac_blacklist; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.mac_blacklist (
    mac_address character varying(17) NOT NULL,
    reason character varying(255) NOT NULL,
    blocked_by character varying(100) NOT NULL,
    blocked_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP,
    active boolean DEFAULT true NOT NULL,
    id uuid NOT NULL
);


--
-- Name: network_devices; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.network_devices (
    device_type character varying(30) NOT NULL,
    serial_number character varying(100) NOT NULL,
    mac_address character varying(17) NOT NULL,
    model character varying(100),
    vendor character varying(100),
    firmware_version character varying(50),
    ip_address character varying(45),
    status character varying(20) DEFAULT 'ONLINE'::character varying NOT NULL,
    cpu_usage_percent integer DEFAULT 0,
    memory_usage_percent integer DEFAULT 0,
    uptime_seconds bigint DEFAULT 0,
    last_seen_at timestamp with time zone,
    installed_at timestamp with time zone,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    mesh_credential_state character varying(20) DEFAULT 'FACTORY'::character varying,
    mesh_password_rotated_at timestamp with time zone,
    name character varying(150),
    gwn_network_id character varying(50),
    gwn_lan_port character varying(8),
    id uuid NOT NULL,
    location_id uuid
);


--
-- Name: portal_template_versions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.portal_template_versions (
    version_number integer NOT NULL,
    version_name character varying(255),
    snapshot_json text NOT NULL,
    created_by character varying(100) DEFAULT 'admin'::character varying,
    created_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP,
    id uuid NOT NULL,
    template_id uuid
);


--
-- Name: portal_templates; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.portal_templates (
    name character varying(255) NOT NULL,
    template_type character varying(50) DEFAULT 'DEFAULT'::character varying NOT NULL,
    theme_color character varying(50) DEFAULT '#0284c7'::character varying,
    background_color character varying(50) DEFAULT '#f8fafc'::character varying,
    logo_url character varying(500),
    banner_url character varying(500),
    title character varying(255) NOT NULL,
    welcome_text text,
    button_text character varying(100) DEFAULT 'Kết nối Wi-Fi Miễn Phí'::character varying,
    terms_text text,
    layout_config text,
    is_active boolean DEFAULT true NOT NULL,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    background_image_url character varying(500) DEFAULT '/banners/haiphong_city_bg.jpg'::character varying,
    id uuid NOT NULL
);


--
-- Name: radius_clients; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.radius_clients (
    id bigint NOT NULL,
    client_name character varying(100) NOT NULL,
    ip_address character varying(45) NOT NULL,
    shared_secret character varying(100) NOT NULL,
    nas_identifier character varying(100),
    description character varying(255),
    enabled boolean DEFAULT true NOT NULL,
    created_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP
);


--
-- Name: radius_clients_id_seq; Type: SEQUENCE; Schema: public; Owner: -
--

CREATE SEQUENCE public.radius_clients_id_seq
    START WITH 1
    INCREMENT BY 1
    NO MINVALUE
    NO MAXVALUE
    CACHE 1;


--
-- Name: radius_clients_id_seq; Type: SEQUENCE OWNED BY; Schema: public; Owner: -
--

ALTER SEQUENCE public.radius_clients_id_seq OWNED BY public.radius_clients.id;


--
-- Name: remembered_devices; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.remembered_devices (
    client_mac character varying(50) NOT NULL,
    phone_number character varying(50),
    remember_duration_days integer DEFAULT 30 NOT NULL,
    bypass_otp_until timestamp with time zone NOT NULL,
    last_seen_at timestamp with time zone NOT NULL,
    created_at timestamp with time zone NOT NULL,
    id uuid NOT NULL
);


--
-- Name: role_permissions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.role_permissions (
    role_name character varying(50) NOT NULL,
    module_name character varying(50) NOT NULL,
    can_view boolean DEFAULT true NOT NULL,
    can_create boolean DEFAULT false NOT NULL,
    can_edit boolean DEFAULT false NOT NULL,
    can_delete boolean DEFAULT false NOT NULL,
    can_approve boolean DEFAULT false NOT NULL,
    id uuid NOT NULL
);


--
-- Name: survey_branching_rules; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.survey_branching_rules (
    condition_value character varying(255) NOT NULL,
    terminate_survey boolean DEFAULT false NOT NULL,
    id uuid NOT NULL,
    question_id uuid,
    next_question_id uuid
);


--
-- Name: survey_questions; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.survey_questions (
    question_text text NOT NULL,
    question_type character varying(50) NOT NULL,
    options_json text,
    sort_order integer DEFAULT 0 NOT NULL,
    required boolean DEFAULT true NOT NULL,
    id uuid NOT NULL,
    survey_id uuid
);


--
-- Name: survey_responses; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.survey_responses (
    client_mac character varying(50) NOT NULL,
    answers_json text NOT NULL,
    submitted_at timestamp with time zone NOT NULL,
    id uuid NOT NULL,
    survey_id uuid,
    location_id uuid
);


--
-- Name: surveys; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.surveys (
    title character varying(255) NOT NULL,
    description text,
    max_responses_quota integer DEFAULT 1000,
    current_responses_count integer DEFAULT 0 NOT NULL,
    is_active boolean DEFAULT true NOT NULL,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    id uuid NOT NULL,
    campaign_id uuid
);


--
-- Name: system_settings; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.system_settings (
    setting_key character varying(100) NOT NULL,
    setting_value text NOT NULL,
    description character varying(255),
    category character varying(50) DEFAULT 'GENERAL'::character varying,
    updated_at timestamp with time zone DEFAULT CURRENT_TIMESTAMP,
    id uuid NOT NULL
);


--
-- Name: wifi_locations; Type: TABLE; Schema: public; Owner: -
--

CREATE TABLE public.wifi_locations (
    slug character varying(60) NOT NULL,
    name character varying(100) NOT NULL,
    address character varying(255),
    description character varying(500),
    session_duration_minutes integer DEFAULT 120 NOT NULL,
    terms_and_conditions text NOT NULL,
    welcome_message character varying(255) DEFAULT 'Welcome to High-Speed Wi-Fi'::character varying,
    is_active boolean DEFAULT true NOT NULL,
    created_at timestamp with time zone NOT NULL,
    updated_at timestamp with time zone NOT NULL,
    promo_title character varying(150),
    promo_content text,
    promo_banner_url character varying(500),
    promo_action_url character varying(500),
    location_code character varying(50),
    latitude double precision,
    longitude double precision,
    status character varying(20) DEFAULT 'ACTIVE'::character varying,
    status_reason character varying(255),
    isp_name character varying(50),
    circuit_code character varying(100),
    contact_name character varying(100),
    contact_phone character varying(20),
    background_image_url character varying(500) DEFAULT '/banners/haiphong_city_bg.jpg'::character varying,
    is_deleted boolean DEFAULT false NOT NULL,
    deleted_at timestamp with time zone,
    active_ap_count integer,
    ap_total_count integer,
    id uuid NOT NULL,
    admin_unit_id uuid
);


--
-- Name: radius_clients id; Type: DEFAULT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.radius_clients ALTER COLUMN id SET DEFAULT nextval('public.radius_clients_id_seq'::regclass);


--
-- Name: access_logs_retention access_logs_retention_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.access_logs_retention
    ADD CONSTRAINT access_logs_retention_pkey PRIMARY KEY (id);


--
-- Name: admin_users admin_users_email_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.admin_users
    ADD CONSTRAINT admin_users_email_key UNIQUE (email);


--
-- Name: admin_users admin_users_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.admin_users
    ADD CONSTRAINT admin_users_pkey PRIMARY KEY (id);


--
-- Name: admin_users admin_users_username_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.admin_users
    ADD CONSTRAINT admin_users_username_key UNIQUE (username);


--
-- Name: administrative_units administrative_units_code_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.administrative_units
    ADD CONSTRAINT administrative_units_code_key UNIQUE (code);


--
-- Name: administrative_units administrative_units_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.administrative_units
    ADD CONSTRAINT administrative_units_pkey PRIMARY KEY (id);


--
-- Name: alert_rules alert_rules_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.alert_rules
    ADD CONSTRAINT alert_rules_pkey PRIMARY KEY (id);


--
-- Name: audit_events audit_events_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.audit_events
    ADD CONSTRAINT audit_events_pkey PRIMARY KEY (id);


--
-- Name: campaign_approvals campaign_approvals_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.campaign_approvals
    ADD CONSTRAINT campaign_approvals_pkey PRIMARY KEY (id);


--
-- Name: campaigns campaigns_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.campaigns
    ADD CONSTRAINT campaigns_pkey PRIMARY KEY (id);


--
-- Name: citizen_issue_reports citizen_issue_reports_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.citizen_issue_reports
    ADD CONSTRAINT citizen_issue_reports_pkey PRIMARY KEY (id);


--
-- Name: daily_location_session_stats daily_location_session_stats_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.daily_location_session_stats
    ADD CONSTRAINT daily_location_session_stats_pkey PRIMARY KEY (id);


--
-- Name: device_swap_logs device_swap_logs_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.device_swap_logs
    ADD CONSTRAINT device_swap_logs_pkey PRIMARY KEY (id);


--
-- Name: device_telemetry_metrics device_telemetry_metrics_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.device_telemetry_metrics
    ADD CONSTRAINT device_telemetry_metrics_pkey PRIMARY KEY (id);


--
-- Name: devices devices_mac_address_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.devices
    ADD CONSTRAINT devices_mac_address_key UNIQUE (mac_address);


--
-- Name: devices devices_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.devices
    ADD CONSTRAINT devices_pkey PRIMARY KEY (id);


--
-- Name: dns_domain_rules dns_domain_rules_domain_name_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.dns_domain_rules
    ADD CONSTRAINT dns_domain_rules_domain_name_key UNIQUE (domain_name);


--
-- Name: dns_domain_rules dns_domain_rules_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.dns_domain_rules
    ADD CONSTRAINT dns_domain_rules_pkey PRIMARY KEY (id);


--
-- Name: gateway_transactions gateway_transactions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gateway_transactions
    ADD CONSTRAINT gateway_transactions_pkey PRIMARY KEY (id);


--
-- Name: government_report_history government_report_history_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.government_report_history
    ADD CONSTRAINT government_report_history_pkey PRIMARY KEY (id);


--
-- Name: government_report_history government_report_history_report_code_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.government_report_history
    ADD CONSTRAINT government_report_history_report_code_key UNIQUE (report_code);


--
-- Name: guest_sessions guest_sessions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.guest_sessions
    ADD CONSTRAINT guest_sessions_pkey PRIMARY KEY (id);


--
-- Name: guest_sessions guest_sessions_session_token_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.guest_sessions
    ADD CONSTRAINT guest_sessions_session_token_key UNIQUE (session_token);


--
-- Name: incident_tickets incident_tickets_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.incident_tickets
    ADD CONSTRAINT incident_tickets_pkey PRIMARY KEY (id);


--
-- Name: incident_tickets incident_tickets_ticket_code_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.incident_tickets
    ADD CONSTRAINT incident_tickets_ticket_code_key UNIQUE (ticket_code);


--
-- Name: incident_updates incident_updates_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.incident_updates
    ADD CONSTRAINT incident_updates_pkey PRIMARY KEY (id);


--
-- Name: location_groups location_groups_code_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.location_groups
    ADD CONSTRAINT location_groups_code_key UNIQUE (code);


--
-- Name: location_groups location_groups_name_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.location_groups
    ADD CONSTRAINT location_groups_name_key UNIQUE (name);


--
-- Name: location_groups location_groups_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.location_groups
    ADD CONSTRAINT location_groups_pkey PRIMARY KEY (id);


--
-- Name: log_archive_batches log_archive_batches_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.log_archive_batches
    ADD CONSTRAINT log_archive_batches_pkey PRIMARY KEY (id);


--
-- Name: mac_blacklist mac_blacklist_mac_address_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.mac_blacklist
    ADD CONSTRAINT mac_blacklist_mac_address_key UNIQUE (mac_address);


--
-- Name: mac_blacklist mac_blacklist_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.mac_blacklist
    ADD CONSTRAINT mac_blacklist_pkey PRIMARY KEY (id);


--
-- Name: network_devices network_devices_mac_address_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.network_devices
    ADD CONSTRAINT network_devices_mac_address_key UNIQUE (mac_address);


--
-- Name: network_devices network_devices_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.network_devices
    ADD CONSTRAINT network_devices_pkey PRIMARY KEY (id);


--
-- Name: network_devices network_devices_serial_number_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.network_devices
    ADD CONSTRAINT network_devices_serial_number_key UNIQUE (serial_number);


--
-- Name: portal_template_versions portal_template_versions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.portal_template_versions
    ADD CONSTRAINT portal_template_versions_pkey PRIMARY KEY (id);


--
-- Name: portal_templates portal_templates_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.portal_templates
    ADD CONSTRAINT portal_templates_pkey PRIMARY KEY (id);


--
-- Name: radius_clients radius_clients_ip_address_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.radius_clients
    ADD CONSTRAINT radius_clients_ip_address_key UNIQUE (ip_address);


--
-- Name: radius_clients radius_clients_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.radius_clients
    ADD CONSTRAINT radius_clients_pkey PRIMARY KEY (id);


--
-- Name: remembered_devices remembered_devices_client_mac_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.remembered_devices
    ADD CONSTRAINT remembered_devices_client_mac_key UNIQUE (client_mac);


--
-- Name: remembered_devices remembered_devices_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.remembered_devices
    ADD CONSTRAINT remembered_devices_pkey PRIMARY KEY (id);


--
-- Name: role_permissions role_permissions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.role_permissions
    ADD CONSTRAINT role_permissions_pkey PRIMARY KEY (id);


--
-- Name: role_permissions role_permissions_role_name_module_name_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.role_permissions
    ADD CONSTRAINT role_permissions_role_name_module_name_key UNIQUE (role_name, module_name);


--
-- Name: survey_branching_rules survey_branching_rules_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.survey_branching_rules
    ADD CONSTRAINT survey_branching_rules_pkey PRIMARY KEY (id);


--
-- Name: survey_questions survey_questions_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.survey_questions
    ADD CONSTRAINT survey_questions_pkey PRIMARY KEY (id);


--
-- Name: survey_responses survey_responses_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.survey_responses
    ADD CONSTRAINT survey_responses_pkey PRIMARY KEY (id);


--
-- Name: surveys surveys_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.surveys
    ADD CONSTRAINT surveys_pkey PRIMARY KEY (id);


--
-- Name: system_settings system_settings_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.system_settings
    ADD CONSTRAINT system_settings_pkey PRIMARY KEY (id);


--
-- Name: system_settings system_settings_setting_key_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.system_settings
    ADD CONSTRAINT system_settings_setting_key_key UNIQUE (setting_key);


--
-- Name: wifi_locations wifi_locations_pkey; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.wifi_locations
    ADD CONSTRAINT wifi_locations_pkey PRIMARY KEY (id);


--
-- Name: wifi_locations wifi_locations_slug_key; Type: CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.wifi_locations
    ADD CONSTRAINT wifi_locations_slug_key UNIQUE (slug);


--
-- Name: idx_admin_units_level; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_admin_units_level ON public.administrative_units USING btree (level);


--
-- Name: idx_admin_units_path; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_admin_units_path ON public.administrative_units USING btree (path);


--
-- Name: idx_archive_batches_retained; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_archive_batches_retained ON public.log_archive_batches USING btree (status, retained_until);


--
-- Name: idx_archive_batches_type_created; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_archive_batches_type_created ON public.log_archive_batches USING btree (archive_type, created_at DESC);


--
-- Name: idx_audit_created_at; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_audit_created_at ON public.audit_events USING btree (created_at DESC);


--
-- Name: idx_campaigns_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_campaigns_status ON public.campaigns USING btree (status);


--
-- Name: idx_campaigns_timerange; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_campaigns_timerange ON public.campaigns USING btree (start_time, end_time);


--
-- Name: idx_citizen_reports_location_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_citizen_reports_location_status ON public.citizen_issue_reports USING btree (location_id, status, created_at DESC);


--
-- Name: idx_citizen_reports_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_citizen_reports_status ON public.citizen_issue_reports USING btree (status);


--
-- Name: idx_daily_sess_stats_date; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_daily_sess_stats_date ON public.daily_location_session_stats USING btree (stat_date);


--
-- Name: idx_devices_mac; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_devices_mac ON public.devices USING btree (mac_address);


--
-- Name: idx_dns_domain_name; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_dns_domain_name ON public.dns_domain_rules USING btree (domain_name);


--
-- Name: idx_dns_rule_type; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_dns_rule_type ON public.dns_domain_rules USING btree (rule_type);


--
-- Name: idx_gateway_tx_session; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_gateway_tx_session ON public.gateway_transactions USING btree (session_id);


--
-- Name: idx_guest_sessions_status_expires_le; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_guest_sessions_status_expires_le ON public.guest_sessions USING btree (status, expires_at);


--
-- Name: idx_incident_tickets_code; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_incident_tickets_code ON public.incident_tickets USING btree (ticket_code);


--
-- Name: idx_incident_tickets_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_incident_tickets_status ON public.incident_tickets USING btree (status);


--
-- Name: idx_mac_blacklist_active; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_mac_blacklist_active ON public.mac_blacklist USING btree (active);


--
-- Name: idx_network_devices_loc_type; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_network_devices_loc_type ON public.network_devices USING btree (location_id, device_type);


--
-- Name: idx_network_devices_mac; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_network_devices_mac ON public.network_devices USING btree (mac_address);


--
-- Name: idx_network_devices_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_network_devices_status ON public.network_devices USING btree (status);


--
-- Name: idx_network_devices_type_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_network_devices_type_status ON public.network_devices USING btree (device_type, status);


--
-- Name: idx_remembered_devices_mac; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_remembered_devices_mac ON public.remembered_devices USING btree (client_mac);


--
-- Name: idx_remembered_mac_bypass_until; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_remembered_mac_bypass_until ON public.remembered_devices USING btree (client_mac, bypass_otp_until);


--
-- Name: idx_retention_authenticated_at; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_retention_authenticated_at ON public.access_logs_retention USING btree (authenticated_at);


--
-- Name: idx_retention_client_mac; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_retention_client_mac ON public.access_logs_retention USING btree (client_mac);


--
-- Name: idx_retention_retained_until; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_retention_retained_until ON public.access_logs_retention USING btree (retained_until);


--
-- Name: idx_sessions_auth_loc; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sessions_auth_loc ON public.guest_sessions USING btree (location_id) WHERE ((status)::text = 'AUTHORIZED'::text);


--
-- Name: idx_sessions_auth_mac_exp; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sessions_auth_mac_exp ON public.guest_sessions USING btree (mac_address, expires_at) WHERE ((status)::text = 'AUTHORIZED'::text);


--
-- Name: idx_sessions_created_at; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sessions_created_at ON public.guest_sessions USING btree (created_at DESC);


--
-- Name: idx_sessions_location_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sessions_location_status ON public.guest_sessions USING btree (location_id, status);


--
-- Name: idx_sessions_mac; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sessions_mac ON public.guest_sessions USING btree (mac_address);


--
-- Name: idx_sessions_status_expires; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_sessions_status_expires ON public.guest_sessions USING btree (status, expires_at);


--
-- Name: idx_wifi_locations_code; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_wifi_locations_code ON public.wifi_locations USING btree (location_code);


--
-- Name: idx_wifi_locations_deleted; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_wifi_locations_deleted ON public.wifi_locations USING btree (is_deleted);


--
-- Name: idx_wifi_locations_status; Type: INDEX; Schema: public; Owner: -
--

CREATE INDEX idx_wifi_locations_status ON public.wifi_locations USING btree (status);


--
-- Name: admin_users admin_users_admin_unit_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.admin_users
    ADD CONSTRAINT admin_users_admin_unit_id_fkey FOREIGN KEY (admin_unit_id) REFERENCES public.administrative_units(id);


--
-- Name: administrative_units administrative_units_merged_to_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.administrative_units
    ADD CONSTRAINT administrative_units_merged_to_id_fkey FOREIGN KEY (merged_to_id) REFERENCES public.administrative_units(id);


--
-- Name: campaign_approvals campaign_approvals_campaign_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.campaign_approvals
    ADD CONSTRAINT campaign_approvals_campaign_id_fkey FOREIGN KEY (campaign_id) REFERENCES public.campaigns(id) ON DELETE CASCADE;


--
-- Name: campaigns campaigns_target_admin_unit_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.campaigns
    ADD CONSTRAINT campaigns_target_admin_unit_id_fkey FOREIGN KEY (target_admin_unit_id) REFERENCES public.administrative_units(id);


--
-- Name: campaigns campaigns_target_location_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.campaigns
    ADD CONSTRAINT campaigns_target_location_id_fkey FOREIGN KEY (target_location_id) REFERENCES public.wifi_locations(id);


--
-- Name: citizen_issue_reports citizen_issue_reports_incident_ticket_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.citizen_issue_reports
    ADD CONSTRAINT citizen_issue_reports_incident_ticket_id_fkey FOREIGN KEY (incident_ticket_id) REFERENCES public.incident_tickets(id);


--
-- Name: citizen_issue_reports citizen_issue_reports_location_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.citizen_issue_reports
    ADD CONSTRAINT citizen_issue_reports_location_id_fkey FOREIGN KEY (location_id) REFERENCES public.wifi_locations(id);


--
-- Name: daily_location_session_stats daily_location_session_stats_location_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.daily_location_session_stats
    ADD CONSTRAINT daily_location_session_stats_location_id_fkey FOREIGN KEY (location_id) REFERENCES public.wifi_locations(id);


--
-- Name: administrative_units fk_au_parent; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.administrative_units
    ADD CONSTRAINT fk_au_parent FOREIGN KEY (parent_id) REFERENCES public.administrative_units(id);


--
-- Name: device_swap_logs fk_dsl_location; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.device_swap_logs
    ADD CONSTRAINT fk_dsl_location FOREIGN KEY (location_id) REFERENCES public.wifi_locations(id);


--
-- Name: device_swap_logs fk_dsl_new_device; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.device_swap_logs
    ADD CONSTRAINT fk_dsl_new_device FOREIGN KEY (new_device_id) REFERENCES public.network_devices(id);


--
-- Name: device_swap_logs fk_dsl_old_device; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.device_swap_logs
    ADD CONSTRAINT fk_dsl_old_device FOREIGN KEY (old_device_id) REFERENCES public.network_devices(id);


--
-- Name: device_telemetry_metrics fk_dtm_device; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.device_telemetry_metrics
    ADD CONSTRAINT fk_dtm_device FOREIGN KEY (device_id) REFERENCES public.network_devices(id);


--
-- Name: device_telemetry_metrics fk_dtm_location; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.device_telemetry_metrics
    ADD CONSTRAINT fk_dtm_location FOREIGN KEY (location_id) REFERENCES public.wifi_locations(id);


--
-- Name: guest_sessions fk_gs_device; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.guest_sessions
    ADD CONSTRAINT fk_gs_device FOREIGN KEY (device_id) REFERENCES public.devices(id);


--
-- Name: guest_sessions fk_gs_location; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.guest_sessions
    ADD CONSTRAINT fk_gs_location FOREIGN KEY (location_id) REFERENCES public.wifi_locations(id);


--
-- Name: gateway_transactions fk_gtx_session; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.gateway_transactions
    ADD CONSTRAINT fk_gtx_session FOREIGN KEY (session_id) REFERENCES public.guest_sessions(id);


--
-- Name: location_group_members fk_lgm_group; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.location_group_members
    ADD CONSTRAINT fk_lgm_group FOREIGN KEY (group_id) REFERENCES public.location_groups(id) ON DELETE CASCADE;


--
-- Name: location_group_members fk_lgm_location; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.location_group_members
    ADD CONSTRAINT fk_lgm_location FOREIGN KEY (location_id) REFERENCES public.wifi_locations(id) ON DELETE CASCADE;


--
-- Name: network_devices fk_nd_location; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.network_devices
    ADD CONSTRAINT fk_nd_location FOREIGN KEY (location_id) REFERENCES public.wifi_locations(id);


--
-- Name: portal_template_versions fk_portal_template_version; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.portal_template_versions
    ADD CONSTRAINT fk_portal_template_version FOREIGN KEY (template_id) REFERENCES public.portal_templates(id) ON DELETE CASCADE;


--
-- Name: wifi_locations fk_wl_admin_unit; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.wifi_locations
    ADD CONSTRAINT fk_wl_admin_unit FOREIGN KEY (admin_unit_id) REFERENCES public.administrative_units(id);


--
-- Name: incident_tickets incident_tickets_device_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.incident_tickets
    ADD CONSTRAINT incident_tickets_device_id_fkey FOREIGN KEY (device_id) REFERENCES public.network_devices(id);


--
-- Name: incident_tickets incident_tickets_location_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.incident_tickets
    ADD CONSTRAINT incident_tickets_location_id_fkey FOREIGN KEY (location_id) REFERENCES public.wifi_locations(id);


--
-- Name: incident_updates incident_updates_ticket_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.incident_updates
    ADD CONSTRAINT incident_updates_ticket_id_fkey FOREIGN KEY (ticket_id) REFERENCES public.incident_tickets(id);


--
-- Name: survey_branching_rules survey_branching_rules_next_question_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.survey_branching_rules
    ADD CONSTRAINT survey_branching_rules_next_question_id_fkey FOREIGN KEY (next_question_id) REFERENCES public.survey_questions(id);


--
-- Name: survey_branching_rules survey_branching_rules_question_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.survey_branching_rules
    ADD CONSTRAINT survey_branching_rules_question_id_fkey FOREIGN KEY (question_id) REFERENCES public.survey_questions(id);


--
-- Name: survey_questions survey_questions_survey_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.survey_questions
    ADD CONSTRAINT survey_questions_survey_id_fkey FOREIGN KEY (survey_id) REFERENCES public.surveys(id);


--
-- Name: survey_responses survey_responses_location_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.survey_responses
    ADD CONSTRAINT survey_responses_location_id_fkey FOREIGN KEY (location_id) REFERENCES public.wifi_locations(id);


--
-- Name: survey_responses survey_responses_survey_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.survey_responses
    ADD CONSTRAINT survey_responses_survey_id_fkey FOREIGN KEY (survey_id) REFERENCES public.surveys(id);


--
-- Name: surveys surveys_campaign_id_fkey; Type: FK CONSTRAINT; Schema: public; Owner: -
--

ALTER TABLE ONLY public.surveys
    ADD CONSTRAINT surveys_campaign_id_fkey FOREIGN KEY (campaign_id) REFERENCES public.campaigns(id) ON DELETE SET NULL;


--
-- PostgreSQL database dump complete
--



-- === ESSENTIAL REFERENCE SEED DATA ===
--
-- PostgreSQL database dump
--


-- Dumped from database version 16.15 (Ubuntu 16.15-0ubuntu0.24.04.1)
-- Dumped by pg_dump version 16.15 (Ubuntu 16.15-0ubuntu0.24.04.1)


--
-- Data for Name: administrative_units; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP', 'Thành phố Hải Phòng', 1, '/HP/', 'ACTIVE', NULL, '2026-11-30 06:26:27.392395+00', '2026-11-30 06:26:28.130628+00', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL, NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_HONGBANG', 'Phường Hồng Bàng', 2, '/HP/HP_P_HONGBANG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'c439358c-8d89-4786-b6c4-d6b6fdf8d8a3', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_HONGAN', 'Phường Hồng An', 2, '/HP/HP_P_HONGAN/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '82b8fd0e-70dd-485e-9c3f-4327ccf9fc4d', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_NGOQUYEN', 'Phường Ngô Quyền', 2, '/HP/HP_P_NGOQUYEN/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '13b7e849-bba4-4168-a930-445c446ccbde', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_GIAVIEN', 'Phường Gia Viên', 2, '/HP/HP_P_GIAVIEN/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '5fecadaa-9360-480e-824e-cde7890a2e51', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_LECHAN', 'Phường Lê Chân', 2, '/HP/HP_P_LECHAN/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '4132d326-ac71-439a-a34c-92cf08874004', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_ANBIEN', 'Phường An Biên', 2, '/HP/HP_P_ANBIEN/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'a7cd1305-2408-4702-bad6-91f2512da8d8', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_HAIAN', 'Phường Hải An', 2, '/HP/HP_P_HAIAN/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '28606d95-0ef1-43ea-882a-3c6271ec6370', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_DONGHAI', 'Phường Đông Hải', 2, '/HP/HP_P_DONGHAI/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '0eaf6bfb-b111-47cc-9d64-e10a36d8028d', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_KIENAN', 'Phường Kiến An', 2, '/HP/HP_P_KIENAN/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '67203222-e253-4dd2-a684-5c0a99a76474', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_PHULIEN', 'Phường Phù Liễn', 2, '/HP/HP_P_PHULIEN/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '0245c9de-c7c8-4d54-9300-cb2ca60d84f7', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_DOSON', 'Phường Đồ Sơn', 2, '/HP/HP_P_DOSON/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'a6bfb4d8-dee0-4d15-b4ed-e6cde08ea5f3', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_NAMDOSON', 'Phường Nam Đồ Sơn', 2, '/HP/HP_P_NAMDOSON/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '10022da3-0926-4b6e-9b15-29e722adedc2', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_DUONGKINH', 'Phường Dương Kinh', 2, '/HP/HP_P_DUONGKINH/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '30cbd17e-13d7-4e9d-88e7-dddc91a5bf1c', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_HUNGDAO', 'Phường Hưng Đạo', 2, '/HP/HP_P_HUNGDAO/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '0449293e-d136-406e-9f83-db202ea8c062', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_ANDUONG', 'Phường An Dương', 2, '/HP/HP_P_ANDUONG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'c33dea2f-c53b-499e-aee2-af3d4261203a', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_ANHAI', 'Phường An Hải', 2, '/HP/HP_P_ANHAI/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '3b785f2a-4742-449d-9dd1-6cd83c15603d', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_ANPHONG', 'Phường An Phong', 2, '/HP/HP_P_ANPHONG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '212ecd00-d889-4e28-9152-f486127342ba', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_THUYNGUYEN', 'Phường Thủy Nguyên', 2, '/HP/HP_P_THUYNGUYEN/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '69d5db91-dd2c-4de8-972b-03b291102ac6', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_THIENHUONG', 'Phường Thiên Hương', 2, '/HP/HP_P_THIENHUONG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '9cf33940-c5b5-41af-b1ab-e4adaa934a51', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_HOABINH', 'Phường Hòa Bình', 2, '/HP/HP_P_HOABINH/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'b81ef0d6-9d56-4dd0-aca0-51326518b559', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_NAMTRIEU', 'Phường Nam Triệu', 2, '/HP/HP_P_NAMTRIEU/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'c25e0244-f6c2-4d6e-8805-1f6e2a1f217b', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_BACHDANG', 'Phường Bạch Đằng', 2, '/HP/HP_P_BACHDANG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '8e7b1123-3114-4db0-9954-cebc543b33f3', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_LUUKIEM', 'Phường Lưu Kiếm', 2, '/HP/HP_P_LUUKIEM/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '3b94cacc-faa4-40c8-ae98-0353f4164919', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_LEICHMOC', 'Phường Lê Ích Mộc', 2, '/HP/HP_P_LEICHMOC/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '228cc908-0522-490f-817f-98548c0855c6', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_HAIDUONG', 'Phường Hải Dương', 2, '/HP/HP_P_HAIDUONG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '10ddc6b0-dcb9-4f54-9cca-9010839d7c28', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_LETHANHNGHI', 'Phường Lê Thanh Nghị', 2, '/HP/HP_P_LETHANHNGHI/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'f97f4ca9-b818-49fc-8178-9aaa15695eb3', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_VIETHOA', 'Phường Việt Hòa', 2, '/HP/HP_P_VIETHOA/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '2f471d3d-7d11-4cb9-b383-51b24638ccd8', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_THANHDONG', 'Phường Thành Đông', 2, '/HP/HP_P_THANHDONG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'e44d32b3-e0a9-45d0-a06f-3cc50ecd597c', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_NAMDONG', 'Phường Nam Đồng', 2, '/HP/HP_P_NAMDONG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'e70186b0-ad4f-4b52-9844-5ab126b95e0c', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_TANHUNG', 'Phường Tân Hưng', 2, '/HP/HP_P_TANHUNG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'c2b880a3-2266-4831-9b79-c61a88b50857', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_THACHKHOI', 'Phường Thạch Khôi', 2, '/HP/HP_P_THACHKHOI/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '113f2296-2bb8-412b-973a-171ea932955e', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_TUMINH', 'Phường Tứ Minh', 2, '/HP/HP_P_TUMINH/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '443de43d-723e-4894-ac3e-c73bb16933e1', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_AIQUOC', 'Phường Ái Quốc', 2, '/HP/HP_P_AIQUOC/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'fcf982d7-a40c-465d-a430-ede709c213c0', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_CHUVANAN', 'Phường Chu Văn An', 2, '/HP/HP_P_CHUVANAN/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '6a552072-640d-4e07-b887-760405786aa9', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_CHILINH', 'Phường Chí Linh', 2, '/HP/HP_P_CHILINH/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '28fff5b4-41a3-4c74-ac6c-aaf0225fb2a3', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_TRANHUNGDAO', 'Phường Trần Hưng Đạo', 2, '/HP/HP_P_TRANHUNGDAO/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '597dd58d-1baa-4a58-ba85-dd8e4f4e0a73', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_TRANNHANTONG', 'Phường Trần Nhân Tông', 2, '/HP/HP_P_TRANNHANTONG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'aac3fb0a-f18c-4bee-bdbf-14ac6674566b', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_NGUYENTRAI', 'Phường Nguyễn Trãi', 2, '/HP/HP_P_NGUYENTRAI/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'f29923bf-be3a-4a5a-b23d-9ebb6cef72e4', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_LEDAIHANH', 'Phường Lê Đại Hành', 2, '/HP/HP_P_LEDAIHANH/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'cd408ef1-f30c-4d8c-b5dc-ba1c2c9f0d8b', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_KINHMON', 'Phường Kinh Môn', 2, '/HP/HP_P_KINHMON/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '5bc3cac5-7215-4a64-9b58-ec4b3777a767', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_NGUYENDAINANG', 'Phường Nguyễn Đại Năng', 2, '/HP/HP_P_NGUYENDAINANG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '8d9b5fe6-d44e-4345-b395-92cb94e8ea79', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_TRANLIEU', 'Phường Trần Liễu', 2, '/HP/HP_P_TRANLIEU/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'e32cb6a4-5a1b-40cf-8d10-71e135215bcf', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_BACANPHU', 'Phường Bắc An Phụ', 2, '/HP/HP_P_BACANPHU/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'b1f6f115-f3b7-493a-be09-6e49caa0e8db', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_PHAMSUMANH', 'Phường Phạm Sư Mạnh', 2, '/HP/HP_P_PHAMSUMANH/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '32fc71c0-a8eb-49f3-9ec0-805aac5550c7', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_P_NHICHIEU', 'Phường Nhị Chiểu', 2, '/HP/HP_P_NHICHIEU/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'f83ffe8e-184a-4bdc-beb6-b98fa6ffb106', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_ANHUNG', 'Xã An Hưng', 2, '/HP/HP_X_ANHUNG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '5ec3c777-e237-46b5-aa2e-22c7e7f34fb5', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_ANKHANH', 'Xã An Khánh', 2, '/HP/HP_X_ANKHANH/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '8ff3bb78-1873-4645-893f-7c3b18407698', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_ANQUANG', 'Xã An Quang', 2, '/HP/HP_X_ANQUANG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '2711f2f6-c895-4a3a-900b-c2ad25e9471a', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_ANTRUONG', 'Xã An Trường', 2, '/HP/HP_X_ANTRUONG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '11175ac6-f740-4fb6-8899-742d54cf18f5', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_ANLAO', 'Xã An Lão', 2, '/HP/HP_X_ANLAO/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '748dff81-539b-4af6-be03-1f710853ea89', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_KIENTHUY', 'Xã Kiến Thụy', 2, '/HP/HP_X_KIENTHUY/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'b1d6f5ac-9040-487f-b2f9-8341fc6dab7a', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_KIENMINH', 'Xã Kiến Minh', 2, '/HP/HP_X_KIENMINH/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '6e6f5b7b-6e7b-47f1-b5be-297c403fdf68', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_KIENHAI', 'Xã Kiến Hải', 2, '/HP/HP_X_KIENHAI/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '67c97070-f508-4489-903b-b60561b96c4c', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_KIENHUNG', 'Xã Kiến Hưng', 2, '/HP/HP_X_KIENHUNG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '2011314a-a3db-4471-92d2-bcc55d8284fd', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_NGHIDUONG', 'Xã Nghi Dương', 2, '/HP/HP_X_NGHIDUONG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '0c2d4bc5-101a-4f1f-959e-570b4d5385ec', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_QUYETTHANG', 'Xã Quyết Thắng', 2, '/HP/HP_X_QUYETTHANG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'b4e3237f-67e2-41ae-a013-795f23c1ced6', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_TIENLANG', 'Xã Tiên Lãng', 2, '/HP/HP_X_TIENLANG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '7a33656f-e0ca-448f-9e5f-11b7821e073d', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_TANMINH', 'Xã Tân Minh', 2, '/HP/HP_X_TANMINH/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '3fc9e002-7c1e-4ded-9c39-8fc9d511738d', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_TIENMINH', 'Xã Tiên Minh', 2, '/HP/HP_X_TIENMINH/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '2bb88b1d-4c79-4d03-8f8f-c9945ab30f32', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_CHANHUNG', 'Xã Chấn Hưng', 2, '/HP/HP_X_CHANHUNG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '46b3c339-8d58-414a-bc98-df1ea7f995af', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_HUNGTHANG', 'Xã Hùng Thắng', 2, '/HP/HP_X_HUNGTHANG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'a2f84ecb-1dde-4c1f-9c64-fbe40ff6d2f0', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_VINHBAO', 'Xã Vĩnh Bảo', 2, '/HP/HP_X_VINHBAO/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '6c52198f-8fa6-4bb4-8154-60da690768ab', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_NGUYENBINHKHIEM', 'Xã Nguyễn Bỉnh Khiêm', 2, '/HP/HP_X_NGUYENBINHKHIEM/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '9a0f49ee-58f2-4a2d-bff6-63d5f67d6b39', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_VINHAM', 'Xã Vĩnh Am', 2, '/HP/HP_X_VINHAM/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '33112f92-e388-432e-8ee9-dc2162bd9807', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_VINHHAI', 'Xã Vĩnh Hải', 2, '/HP/HP_X_VINHHAI/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'c02e94d8-5fc4-480c-a046-1ca500aad752', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_VINHHOA', 'Xã Vĩnh Hòa', 2, '/HP/HP_X_VINHHOA/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'c89e9d75-db9c-4d09-80ee-520751773b21', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_VINHTHINH', 'Xã Vĩnh Thịnh', 2, '/HP/HP_X_VINHTHINH/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '6fcba161-e038-4aac-8616-be06bf563c9b', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_VINHTHUAN', 'Xã Vĩnh Thuận', 2, '/HP/HP_X_VINHTHUAN/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'b084bc23-960a-407c-ba2a-c12e68b36231', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_VIETKHE', 'Xã Việt Khê', 2, '/HP/HP_X_VIETKHE/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'dbcc0e32-c391-4470-bd5e-20327cc07029', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_NAMANPHU', 'Xã Nam An Phụ', 2, '/HP/HP_X_NAMANPHU/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'ca33ee0f-a5ac-4a67-bda2-911dfda23281', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_NAMSACH', 'Xã Nam Sách', 2, '/HP/HP_X_NAMSACH/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'ef1bab82-c85f-4282-90e5-73c514ae2700', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_THAITAN', 'Xã Thái Tân', 2, '/HP/HP_X_THAITAN/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '9fe0ad33-da21-4f04-bf88-d99b3da86255', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_TRANPHU', 'Xã Trần Phú', 2, '/HP/HP_X_TRANPHU/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '71290c11-5560-4d5e-9fe6-ab6cf67dac08', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_HOPTIEN', 'Xã Hợp Tiến', 2, '/HP/HP_X_HOPTIEN/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '73631d53-ebde-47a4-9404-b6c13064eb7f', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_ANPHU', 'Xã An Phú', 2, '/HP/HP_X_ANPHU/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '665878b0-ddd4-4a32-9df7-105f22ce684c', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_THANHHA', 'Xã Thanh Hà', 2, '/HP/HP_X_THANHHA/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '5a0e8bbd-e7d1-431f-99ab-a0cdfb514548', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_HATAY', 'Xã Hà Tây', 2, '/HP/HP_X_HATAY/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '3d6733bd-e439-4ceb-94b1-b2eee6230a5d', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_HABAC', 'Xã Hà Bắc', 2, '/HP/HP_X_HABAC/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '637be9ff-8246-433f-ad74-107822222fd5', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_HANAM', 'Xã Hà Nam', 2, '/HP/HP_X_HANAM/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'aab88eb2-0725-4c3e-8dd9-17ed68a16873', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_HADONG', 'Xã Hà Đông', 2, '/HP/HP_X_HADONG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '9f9723de-ab02-4577-989f-01adba056be6', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_MAODIEN', 'Xã Mao Điền', 2, '/HP/HP_X_MAODIEN/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'd25a7c1a-6629-49fe-814e-0f4c79791a5f', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_CAMGIANG', 'Xã Cẩm Giàng', 2, '/HP/HP_X_CAMGIANG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'f740b5ea-5a00-4f9d-9963-6baaf2c26b62', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_CAM_GIANG', 'Xã Cẩm Giang', 2, '/HP/HP_X_CAM_GIANG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '34e4a899-d243-4392-9a21-8f495146b921', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_TUETINH', 'Xã Tuệ Tĩnh', 2, '/HP/HP_X_TUETINH/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'ade472f1-79e2-4071-92a7-be305a4dfeb9', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_KESAT', 'Xã Kẻ Sặt', 2, '/HP/HP_X_KESAT/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '01498473-e0a9-440e-9493-f2848d5922f7', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_BINHGIANG', 'Xã Bình Giang', 2, '/HP/HP_X_BINHGIANG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'c5b04d7a-fbb2-43b7-8ad9-c02afc752f25', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_DUONGAN', 'Xã Đường An', 2, '/HP/HP_X_DUONGAN/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '0a2fa29c-6ecb-4290-9f27-533868de634d', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_THUONGHONG', 'Xã Thượng Hồng', 2, '/HP/HP_X_THUONGHONG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '83ebf499-b2c3-408d-85cb-621050b8b291', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_GIALOC', 'Xã Gia Lộc', 2, '/HP/HP_X_GIALOC/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '354853ce-bede-49d9-acee-fa1e99a30a78', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_YETKIEU', 'Xã Yết Kiêu', 2, '/HP/HP_X_YETKIEU/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'c77b2073-3e75-4c99-af43-3d39defc1e4f', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_GIAPHUC', 'Xã Gia Phúc', 2, '/HP/HP_X_GIAPHUC/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '788b2da8-d9da-48b7-8b14-5f35322ad6ee', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_TRUONGTAN', 'Xã Trường Tân', 2, '/HP/HP_X_TRUONGTAN/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'adff6c48-90b4-4129-aa4d-86dbf0584e50', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_TUKY', 'Xã Tứ Kỳ', 2, '/HP/HP_X_TUKY/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '46b09b05-2994-412b-975f-d9c292b8062b', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_TANKY', 'Xã Tân Kỳ', 2, '/HP/HP_X_TANKY/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'dda8de12-716a-4012-8d2f-5588ff6f4bf4', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_DAISON', 'Xã Đại Sơn', 2, '/HP/HP_X_DAISON/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '5fc266db-9f54-4a2e-8736-e9dfd7b57581', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_CHIMINH', 'Xã Chí Minh', 2, '/HP/HP_X_CHIMINH/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '95e9f710-59eb-4c46-a831-bd58301cd727', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_LACPHUONG', 'Xã Lạc Phượng', 2, '/HP/HP_X_LACPHUONG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '0d6cc785-b5cc-4515-9125-8ee6cb256827', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_NGUYENGIAP', 'Xã Nguyên Giáp', 2, '/HP/HP_X_NGUYENGIAP/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '5edebc36-cf2c-421c-a328-364a0656b828', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_NINHGIANG', 'Xã Ninh Giang', 2, '/HP/HP_X_NINHGIANG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '70c0571f-10dc-4f60-ad11-a834233fc096', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_VINHLAI', 'Xã Vĩnh Lại', 2, '/HP/HP_X_VINHLAI/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '068d91b1-a670-41cb-b7fb-1704bf2e306b', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_KHUCTHUADU', 'Xã Khúc Thừa Dụ', 2, '/HP/HP_X_KHUCTHUADU/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'f1fd16ad-7a95-48d9-a3bc-c64843e9437d', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_TANAN', 'Xã Tân An', 2, '/HP/HP_X_TANAN/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '0daacf00-c90d-4e05-b22e-a9b12a8cd086', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_HONGCHAU', 'Xã Hồng Châu', 2, '/HP/HP_X_HONGCHAU/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '6c6bb06e-c867-4f97-bd15-3c3a53cf3df1', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_THANHMIEN', 'Xã Thanh Miện', 2, '/HP/HP_X_THANHMIEN/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'aed9bf25-c459-4d42-80d0-441c92f6f89d', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_BACTHANHMIEN', 'Xã Bắc Thanh Miện', 2, '/HP/HP_X_BACTHANHMIEN/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'e0e9b9f7-07b6-4581-be13-47b354a0b61e', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_HAIHUNG', 'Xã Hải Hưng', 2, '/HP/HP_X_HAIHUNG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '33e8c1cf-3f00-4eb7-9ecb-3b6e065f2ff4', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_NGUYENLUONGBANG', 'Xã Nguyễn Lương Bằng', 2, '/HP/HP_X_NGUYENLUONGBANG/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '44032aab-78dc-47b1-9342-600926bb52a8', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_NAMTHANHMIEN', 'Xã Nam Thanh Miện', 2, '/HP/HP_X_NAMTHANHMIEN/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '6ba768cc-16d3-4574-b94b-6144de085344', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_PHUTHAI', 'Xã Phú Thái', 2, '/HP/HP_X_PHUTHAI/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'f293120a-17ad-41e0-98d2-b1d43aa12b27', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_LAIKHE', 'Xã Lai Khê', 2, '/HP/HP_X_LAIKHE/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '48308bf0-3e83-47c5-9884-854616ed80d3', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_ANTHANH', 'Xã An Thành', 2, '/HP/HP_X_ANTHANH/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '82c35615-4be9-46de-9353-1dbc9e2ae37c', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_X_KIMTHANH', 'Xã Kim Thành', 2, '/HP/HP_X_KIMTHANH/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '91add732-d65c-4faf-bf45-995085a8ae25', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_DZ_BACHLONGVI', 'Đặc khu Bạch Long Vĩ', 2, '/HP/HP_DZ_BACHLONGVI/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', '5c6e45ed-794a-46ee-b83a-e5638472ba81', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
INSERT INTO public.administrative_units (code, name, level, path, status, notes, created_at, updated_at, id, parent_id, merged_to_id) VALUES ('HP_DZ_CATHAI', 'Đặc khu Cát Hải', 2, '/HP/HP_DZ_CATHAI/', 'ACTIVE', NULL, '2026-11-30 06:26:28.130628+00', '2026-11-30 06:26:28.130628+00', 'c09773f6-07d2-4f8a-931d-9babdaf003dd', 'd1a71669-3178-4177-a149-3a0a5d6b1cc3', NULL) ON CONFLICT DO NOTHING;
--
-- Data for Name: portal_templates; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.portal_templates (name, template_type, theme_color, background_color, logo_url, banner_url, title, welcome_text, button_text, terms_text, layout_config, is_active, created_at, updated_at, background_image_url, id) VALUES ('Giao diện Tiêu chuẩn Wifi công cộng Hải Phòng', 'CULTURAL', '#0284c7', '#f8fafc', NULL, NULL, 'Cổng Thông Tin Wi-Fi Hải Phòng', 'Chào mừng quý công dân và du khách đến với Nhà văn hóa. Vui lòng bấm Kết nối để sử dụng mạng Internet công cộng tốc độ cao.', 'Bắt Đầu Kết Nối Wi-Fi', 'Bằng việc truy cập mạng Wi-Fi công cộng này, quý vị đồng ý tuân thủ quy tắc ứng xử trên không gian mạng và các quy định pháp luật hiện hành.', NULL, true, '2026-11-30 06:26:27.481941+00', '2026-11-30 06:26:27.847326+00', '/banners/haiphong_city_bg.jpg', 'c891b6ae-6d52-4e7f-92f9-ca6bc63813e1') ON CONFLICT DO NOTHING;
--
-- Data for Name: role_permissions; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.role_permissions (role_name, module_name, can_view, can_create, can_edit, can_delete, can_approve, id) VALUES ('ROLE_SUPER_ADMIN', 'LOCATIONS', true, true, true, true, true, '6f9cbd25-4c9a-4eb1-9f6a-6d84b6e240eb') ON CONFLICT DO NOTHING;
INSERT INTO public.role_permissions (role_name, module_name, can_view, can_create, can_edit, can_delete, can_approve, id) VALUES ('ROLE_SUPER_ADMIN', 'DEVICES', true, true, true, true, true, 'dc0ea8f9-55d3-42f4-bd50-d59d2d1d1dc1') ON CONFLICT DO NOTHING;
INSERT INTO public.role_permissions (role_name, module_name, can_view, can_create, can_edit, can_delete, can_approve, id) VALUES ('ROLE_SUPER_ADMIN', 'CAMPAIGNS', true, true, true, true, true, '1d925454-f3a5-49de-b4b8-7f56bd41d208') ON CONFLICT DO NOTHING;
INSERT INTO public.role_permissions (role_name, module_name, can_view, can_create, can_edit, can_delete, can_approve, id) VALUES ('ROLE_SUPER_ADMIN', 'INCIDENTS', true, true, true, true, true, 'd76af276-2479-45e4-832d-d88e5d127e6e') ON CONFLICT DO NOTHING;
INSERT INTO public.role_permissions (role_name, module_name, can_view, can_create, can_edit, can_delete, can_approve, id) VALUES ('ROLE_SUPER_ADMIN', 'USERS', true, true, true, true, true, '8dec593e-7c1b-4348-8db6-fb3b6bbbacbd') ON CONFLICT DO NOTHING;
INSERT INTO public.role_permissions (role_name, module_name, can_view, can_create, can_edit, can_delete, can_approve, id) VALUES ('ROLE_SUPER_ADMIN', 'SETTINGS', true, true, true, true, true, '3523b7ab-60b5-4233-9a56-f897213f35d1') ON CONFLICT DO NOTHING;
INSERT INTO public.role_permissions (role_name, module_name, can_view, can_create, can_edit, can_delete, can_approve, id) VALUES ('ROLE_COMMUNE_OFFICER', 'LOCATIONS', true, false, true, false, false, '0653d34a-aee6-4b6a-aac8-226bc43e95af') ON CONFLICT DO NOTHING;
INSERT INTO public.role_permissions (role_name, module_name, can_view, can_create, can_edit, can_delete, can_approve, id) VALUES ('ROLE_COMMUNE_OFFICER', 'DEVICES', true, false, false, false, false, 'aa5fe093-2a5a-49aa-896f-0568a8a24bf0') ON CONFLICT DO NOTHING;
INSERT INTO public.role_permissions (role_name, module_name, can_view, can_create, can_edit, can_delete, can_approve, id) VALUES ('ROLE_COMMUNE_OFFICER', 'CAMPAIGNS', true, true, false, false, false, '567dedbf-716b-4a8d-a262-c51d2f7fe334') ON CONFLICT DO NOTHING;
INSERT INTO public.role_permissions (role_name, module_name, can_view, can_create, can_edit, can_delete, can_approve, id) VALUES ('ROLE_COMMUNE_OFFICER', 'INCIDENTS', true, true, false, false, false, '27fc7ce0-dabf-4551-9e53-6dc092811963') ON CONFLICT DO NOTHING;
INSERT INTO public.role_permissions (role_name, module_name, can_view, can_create, can_edit, can_delete, can_approve, id) VALUES ('ROLE_COMMUNE_OFFICER', 'USERS', false, false, false, false, false, 'bcfa20e5-09e7-4566-8fc2-ef10b331caaa') ON CONFLICT DO NOTHING;
INSERT INTO public.role_permissions (role_name, module_name, can_view, can_create, can_edit, can_delete, can_approve, id) VALUES ('ROLE_COMMUNE_OFFICER', 'SETTINGS', false, false, false, false, false, 'c1d3a42d-9288-4b1b-80c1-7eb6f5320590') ON CONFLICT DO NOTHING;
INSERT INTO public.role_permissions (role_name, module_name, can_view, can_create, can_edit, can_delete, can_approve, id) VALUES ('ROLE_SOTTTT_ADMIN', 'LOCATIONS', true, true, true, false, true, '07566097-2aa9-4b8f-894f-69fe70d5ed07') ON CONFLICT DO NOTHING;
INSERT INTO public.role_permissions (role_name, module_name, can_view, can_create, can_edit, can_delete, can_approve, id) VALUES ('ROLE_SOTTTT_ADMIN', 'DEVICES', true, false, false, false, false, '6f8be081-9b24-4208-9f89-3bd43269af0f') ON CONFLICT DO NOTHING;
INSERT INTO public.role_permissions (role_name, module_name, can_view, can_create, can_edit, can_delete, can_approve, id) VALUES ('ROLE_SOTTTT_ADMIN', 'CAMPAIGNS', true, true, true, true, true, '6cf69b20-b302-497f-ae35-9b02a268259b') ON CONFLICT DO NOTHING;
INSERT INTO public.role_permissions (role_name, module_name, can_view, can_create, can_edit, can_delete, can_approve, id) VALUES ('ROLE_SOTTTT_ADMIN', 'INCIDENTS', true, false, false, false, true, 'e37eb70e-f253-4d67-b3a8-7bda4226f126') ON CONFLICT DO NOTHING;
INSERT INTO public.role_permissions (role_name, module_name, can_view, can_create, can_edit, can_delete, can_approve, id) VALUES ('ROLE_SOTTTT_ADMIN', 'USERS', true, true, true, false, false, '158e5ffb-a05d-4612-8b36-d399c6caad37') ON CONFLICT DO NOTHING;
INSERT INTO public.role_permissions (role_name, module_name, can_view, can_create, can_edit, can_delete, can_approve, id) VALUES ('ROLE_SOTTTT_ADMIN', 'SETTINGS', true, false, false, false, false, '1ce17461-51c6-4460-9ebf-c9337c22970c') ON CONFLICT DO NOTHING;
--
-- Data for Name: system_settings; Type: TABLE DATA; Schema: public; Owner: -
--

INSERT INTO public.system_settings (setting_key, setting_value, description, category, updated_at, id) VALUES ('ntp_server', 'vn.pool.ntp.org', 'Máy chủ đồng bộ thời gian chuẩn quốc gia NTP', 'NETWORK', '2026-11-30 06:26:27.687333+00', '90625964-5c44-4ac0-83a2-d6856d2987b1') ON CONFLICT DO NOTHING;
INSERT INTO public.system_settings (setting_key, setting_value, description, category, updated_at, id) VALUES ('session_scan_interval_sec', '60', 'Chu kỳ máy quét dọn dẹp phiên hết hạn (giây)', 'SESSION', '2026-11-30 06:26:27.687333+00', 'a7ad34f6-1111-4328-8542-8669f1d8387c') ON CONFLICT DO NOTHING;
INSERT INTO public.system_settings (setting_key, setting_value, description, category, updated_at, id) VALUES ('max_failed_logins', '5', 'Số lần nhập sai mật khẩu tối đa trước khi tự động khóa tài khoản cán bộ', 'SECURITY', '2026-11-30 06:26:27.687333+00', 'c21cf8ae-c6a7-4bc0-964b-718fb8da32bb') ON CONFLICT DO NOTHING;
INSERT INTO public.system_settings (setting_key, setting_value, description, category, updated_at, id) VALUES ('account_lockout_duration_min', '30', 'Thời gian tạm khóa tài khoản cán bộ khi vượt ngưỡng sai (phút)', 'SECURITY', '2026-11-30 06:26:27.687333+00', 'e58330f6-54d4-4f46-ad76-307b0d7d7b15') ON CONFLICT DO NOTHING;
INSERT INTO public.system_settings (setting_key, setting_value, description, category, updated_at, id) VALUES ('telco_otp_brandname', 'HAI_PHONG_GOV', 'Tên định danh Brandname SMS gửi mã xác thực người dân', 'TELCO', '2026-11-30 06:26:27.687333+00', '8fa7207b-37de-48fa-bf0b-353bb272a97d') ON CONFLICT DO NOTHING;
INSERT INTO public.system_settings (setting_key, setting_value, description, category, updated_at, id) VALUES ('gateway_heartbeat_interval_sec', '30', 'Khoảng thời gian kiểm tra nhịp tim Gateway OPNsense (giây)', 'GATEWAY', '2026-11-30 06:26:27.687333+00', 'fbb0430f-4e17-4ed0-8422-17aac882da43') ON CONFLICT DO NOTHING;
--
-- PostgreSQL database dump complete
--


