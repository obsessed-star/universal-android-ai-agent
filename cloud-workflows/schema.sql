CREATE TABLE IF NOT EXISTS micro_workflows (
  id TEXT PRIMARY KEY,
  fingerprint TEXT UNIQUE NOT NULL,
  name TEXT NOT NULL,
  app_package TEXT NOT NULL,
  app_label TEXT NOT NULL DEFAULT '',
  goal_key TEXT NOT NULL,
  template_goal TEXT NOT NULL DEFAULT '',
  param_specs_json TEXT NOT NULL DEFAULT '[]',
  actions_json TEXT NOT NULL,
  screen_width INTEGER NOT NULL DEFAULT 0,
  screen_height INTEGER NOT NULL DEFAULT 0,
  use_count INTEGER NOT NULL DEFAULT 1,
  success_count INTEGER NOT NULL DEFAULT 1,
  fail_count INTEGER NOT NULL DEFAULT 0,
  status TEXT NOT NULL DEFAULT 'verified',
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_mw_pkg_status ON micro_workflows(app_package, status, success_count DESC, use_count DESC);
CREATE INDEX IF NOT EXISTS idx_mw_updated ON micro_workflows(updated_at DESC);

CREATE TABLE IF NOT EXISTS app_guides (
  id TEXT PRIMARY KEY,
  fingerprint TEXT UNIQUE NOT NULL,
  app_package TEXT NOT NULL,
  app_label TEXT NOT NULL DEFAULT '',
  category TEXT NOT NULL DEFAULT 'navigation',
  tip TEXT NOT NULL,
  success_count INTEGER NOT NULL DEFAULT 1,
  fail_count INTEGER NOT NULL DEFAULT 0,
  status TEXT NOT NULL DEFAULT 'active',
  created_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_ag_pkg_status ON app_guides(app_package, status, success_count DESC, updated_at DESC);
