package me.roundaround.trove.config.manage.store;

import me.roundaround.trove.config.ConfigPath;
import me.roundaround.trove.config.manage.ModConfigImpl;
import me.roundaround.trove.config.option.BooleanConfigOption;
import me.roundaround.trove.config.option.IntConfigOption;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InMemoryStoreTest {
  private static class TestConfig extends ModConfigImpl implements InMemoryStore {
    BooleanConfigOption flag;
    IntConfigOption number;

    TestConfig() {
      super("testmod", 3);
    }

    @Override
    protected void registerOptions() {
      this.flag = this.register(
          BooleanConfigOption.builder(ConfigPath.of("flag")).setDefaultValue(false).build());
      this.number = this.register(
          IntConfigOption.builder(ConfigPath.of("number")).setDefaultValue(5).build());
    }
  }

  private static TestConfig initialized() {
    TestConfig config = new TestConfig();
    config.init();
    return config;
  }

  @Test
  void initSettlesCleanAtDefaults() {
    TestConfig config = initialized();

    assertTrue(config.isInitialized());
    assertFalse(config.isDirty());
    assertEquals(false, config.flag.getValue());
    assertEquals(5, config.number.getValue());
  }

  @Test
  void writeToStoreCommitsPendingValues() {
    TestConfig config = initialized();

    config.flag.setValue(true);
    config.number.setValue(9);
    assertTrue(config.isDirty());

    config.writeToStore();

    assertFalse(config.isDirty());
    assertEquals(true, config.flag.getValue());
    assertEquals(9, config.number.getValue());
  }

  @Test
  void readFromStoreRevertsPendingToSaved() {
    TestConfig config = initialized();

    config.number.setValue(9);
    config.writeToStore();
    config.number.setValue(42);

    config.readFromStore();

    assertEquals(9, config.number.getPendingValue());
    assertEquals(9, config.number.getValue());
    assertFalse(config.isDirty());
  }

  @Test
  void revertRestoresSavedValue() {
    TestConfig config = initialized();

    config.number.setValue(9);
    config.writeToStore();
    config.number.setValue(42);

    config.number.revert();

    assertEquals(9, config.number.getPendingValue());
  }
}
