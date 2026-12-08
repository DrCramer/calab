-- Relation titles without access (CBF-248, ADR-0182): «Показывать название задач этой доски в
-- связях тем, у кого нет доступа» of the board access settings. MANAGE_BOARD writes it.
--
-- boards.relation_titles  true (the default) = a person who sees a task related to a task of
--                         this board, but not that task, gets its key, title and status in the
--                         task's «Связи» (TaskResponse.locked_related); false = nothing of it.
-- Self-host upgrade: retain the previous access behavior of existing boards.
-- Newly created boards use the upstream default. Constant defaults avoid a table rewrite.

-- +goose Up
ALTER TABLE boards
    ADD COLUMN relation_titles boolean NOT NULL DEFAULT false;
ALTER TABLE boards
    ALTER COLUMN relation_titles SET DEFAULT true;

-- +goose Down
ALTER TABLE boards
    DROP COLUMN relation_titles;
