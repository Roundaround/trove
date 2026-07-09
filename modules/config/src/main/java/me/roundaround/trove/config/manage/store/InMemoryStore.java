package me.roundaround.trove.config.manage.store;

import me.roundaround.trove.config.option.ConfigOption;

/**
 * A {@link ConfigStore} with no backing storage: values live only in memory,
 * starting from each option's default. "Reading" reverts pending edits back to
 * the last committed values and "writing" commits them, so the standard
 * edit/commit/cancel flow — and the config GUI built on it — works unchanged.
 *
 * <p>Intended for detached, screen-lifetime configs: staging editors that
 * collect choices before anything exists to persist them (e.g. a
 * world-creation ruleset), or view models over values sourced from elsewhere.
 * The owner seeds options with {@code setValue} + {@code writeToStore()} and
 * harvests committed values with {@code getValue} when done.
 */
public interface InMemoryStore extends ConfigStore {
  @Override
  default void readFromStore() {
    this.getAll().forEach(ConfigOption::revert);
  }

  @Override
  default void writeToStore() {
    this.setStoreSuppliedVersion(this.getVersion());
    this.getAll().forEach(ConfigOption::commit);
  }
}
