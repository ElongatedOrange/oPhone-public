package com.elongatedorange.ophone.core.ui.scene;

import java.util.Objects;

public sealed interface TextureRef {
    int gridW();

    int gridH();

    record Block(String sprite) implements TextureRef {
        public Block {
            Objects.requireNonNull(sprite, "sprite");
        }

        @Override
        public int gridW() {
            return 16;
        }

        @Override
        public int gridH() {
            return 16;
        }
    }

    record Entity(String path, int w, int h) implements TextureRef {
        public Entity {
            Objects.requireNonNull(path, "path");
        }

        @Override
        public int gridW() {
            return w;
        }

        @Override
        public int gridH() {
            return h;
        }
    }

    record Builtin(String name, int w, int h) implements TextureRef {
        public Builtin {
            Objects.requireNonNull(name, "name");
        }

        @Override
        public int gridW() {
            return w;
        }

        @Override
        public int gridH() {
            return h;
        }
    }

    record Skin() implements TextureRef {
        @Override
        public int gridW() {
            return 64;
        }

        @Override
        public int gridH() {
            return 64;
        }
    }
}
