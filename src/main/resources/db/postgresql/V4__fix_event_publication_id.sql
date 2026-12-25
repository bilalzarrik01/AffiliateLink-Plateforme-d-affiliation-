ALTER TABLE event_publication ALTER COLUMN id TYPE UUID USING id::uuid;
