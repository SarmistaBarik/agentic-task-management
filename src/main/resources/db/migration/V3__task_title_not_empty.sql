-- BR-03 safety net: a saved title can never be empty. The application strips the title and rejects
-- whitespace-only input before saving; this constraint catches any path that bypasses that.
ALTER TABLE task ADD CONSTRAINT ck_task_title_not_empty CHECK (title <> '');
