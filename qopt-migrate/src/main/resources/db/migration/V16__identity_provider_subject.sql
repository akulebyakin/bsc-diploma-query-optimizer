-- Sign-in through Keycloak (ADR 0019): a platform account is linked to its Keycloak user by the subject claim (a UUID),
-- and new accounts have no platform password. The format CHECK of password_hash stays: a value that is present must
-- still be a bcrypt or Argon2id hash. password_hash is removed by a later migration once no account uses it.
-- Checklist of docs/database/security.md section 3: no new table; idp_subject identifies a person at the identity
-- provider, so app_read gets no SELECT on it (its column grants on user_account stay as they are); app_write keeps
-- its table-level rights; svc_api reads it and writes it when it links or creates an account.
ALTER TABLE user_account ADD COLUMN idp_subject uuid;
ALTER TABLE user_account ADD CONSTRAINT user_account_idp_subject_uq UNIQUE (idp_subject);
ALTER TABLE user_account ALTER COLUMN password_hash DROP NOT NULL;
COMMENT ON COLUMN user_account.idp_subject IS 'Subject (sub claim) of the linked Keycloak user; NULL until the first sign-in through Keycloak';
COMMENT ON COLUMN user_account.password_hash IS 'Hash of a password of the retired form sign-in (ADR 0009); NULL for accounts that sign in through Keycloak';
GRANT SELECT (idp_subject), INSERT (idp_subject), UPDATE (idp_subject) ON user_account TO svc_api;
