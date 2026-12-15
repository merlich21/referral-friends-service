CREATE TABLE IF NOT EXISTS users (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    login TEXT NOT NULL COLLATE NOCASE UNIQUE,
    referral_code TEXT NOT NULL UNIQUE CHECK(length(referral_code)=8),
    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP);


CREATE TABLE IF NOT EXISTS referrals (
    invited_user_id INTEGER PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    inviter_user_id INTEGER NOT NULL REFERENCES users(id),
    created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK(invited_user_id <> inviter_user_id));


CREATE INDEX IF NOT EXISTS idx_referrals_inviter ON referrals(inviter_user_id);


CREATE TABLE IF NOT EXISTS friend_requests (id INTEGER PRIMARY KEY AUTOINCREMENT, sender_id INTEGER NOT NULL REFERENCES users(id), recipient_id INTEGER NOT NULL REFERENCES users(id), status TEXT NOT NULL CHECK(status IN ('pending','accepted','rejected','cancelled')), created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP, updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP, CHECK(sender_id <> recipient_id));


CREATE INDEX IF NOT EXISTS idx_requests_recipient_status ON friend_requests(recipient_id,status);


CREATE INDEX IF NOT EXISTS idx_requests_sender_status ON friend_requests(sender_id,status);


CREATE TABLE IF NOT EXISTS friendships (user_low INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE, user_high INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE, created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP, PRIMARY KEY(user_low,user_high), CHECK(user_low < user_high));
