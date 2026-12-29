//#file-if VOICE
package com.eeeeeeruki.minecrafttweak.client.voice;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.PrintStream;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * VOICEVOX CORE で声を作る小さなプログラム。ゲームとは別のプロセスで動かす
 * （CORE が落ちてもゲームは落ちず、使ったメモリもゲームと混ざらない）。
 *
 * ゲームやこのmodのほかのクラスは使わない（このクラスのファイルだけを取り出して動かすため）。
 * CORE は、同意した人だけがあとから入れるので、リフレクションで呼ぶ。
 * 公式の Java 版の公開メソッドは Gson が要るので、その中で使われている JSON の文字列を返すメソッドを直接呼ぶ
 * （入れる CORE の版は VoxCore で1つに決めてあるので、ずれない）。
 *
 * 引数: ONNX Runtime のファイル、辞書のフォルダ、スレッドの数、「声の番号,…=vvm のファイル」…
 * 標準入力: 声の番号(int)、速さ％(int)、文の長さ(int)、文(UTF-8)
 * 標準出力: 準備ができたら 'R'。返事は 0 か 1（失敗）、長さ(int)、WAV か失敗の理由(UTF-8)
 */
public final class VoxCoreProcess {
    /** 同時に読み込んでおく声のファイルの数。多いほどメモリを使う。 */
    private static final int MAX_LOADED = 4;
    private static final String PKG = "jp.hiroshiba.voicevoxcore.";

    private VoxCoreProcess() {
    }

    public static void main(String[] args) throws Exception {
        DataOutputStream out = new DataOutputStream(new BufferedOutputStream(System.out));
        System.setOut(new PrintStream(System.err, true)); // 標準出力は返事だけに使う
        DataInputStream in = new DataInputStream(new BufferedInputStream(System.in));

        Class<?> ortClass = Class.forName(PKG + "blocking.Onnxruntime");
        Class<?> jtalkClass = Class.forName(PKG + "blocking.OpenJtalk");
        Class<?> synthClass = Class.forName(PKG + "blocking.Synthesizer");
        Class<?> modelClass = Class.forName(PKG + "blocking.VoiceModelFile");
        Class<?> existing = Class.forName(PKG + "OnExistingVoiceModelId");

        Object loader = ortClass.getMethod("loadOnce").invoke(null);
        loader.getClass().getMethod("filename", String.class).invoke(loader, args[0]);
        Object ort = loader.getClass().getMethod("perform").invoke(loader);
        Object jtalk = jtalkClass.getConstructor(String.class).newInstance(args[1]);
        Object builder = synthClass.getMethod("builder", ortClass, jtalkClass).invoke(null, ort, jtalk);
        builder.getClass().getMethod("cpuNumThreads", int.class).invoke(builder, Integer.parseInt(args[2]));
        Object synth = builder.getClass().getMethod("build").invoke(builder);

        Method load = hidden(synthClass, "rsLoadVoiceModel", modelClass, existing);
        Method unload = hidden(synthClass, "rsUnloadVoiceModel", UUID.class);
        Method query = hidden(synthClass, "rsCreateAudioQuery", String.class, int.class);
        Method synthesis = hidden(synthClass, "rsSynthesis", String.class, int.class, boolean.class);
        Method open = hidden(modelClass, "rsOpen", String.class);
        Method id = hidden(modelClass, "rsGetId");
        Method close = hidden(modelClass, "rsClose");
        Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
        Field unsafeField = unsafeClass.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        Object unsafe = unsafeField.get(null);
        Method allocate = unsafeClass.getMethod("allocateInstance", Class.class);

        Map<Integer, String> files = new HashMap<>();
        for (int i = 3; i < args.length; i++) {
            int eq = args[i].indexOf('=');
            for (String style : args[i].substring(0, eq).split(",")) {
                files.put(Integer.parseInt(style), args[i].substring(eq + 1));
            }
        }
        LinkedHashMap<String, Object> loaded = new LinkedHashMap<>(16, 0.75f, true); // 使った順

        out.writeByte('R');
        out.flush();
        while (true) {
            int style;
            try {
                style = in.readInt();
            } catch (EOFException e) {
                break; // ゲームが終わった
            }
            int speed = in.readInt();
            byte[] raw = new byte[in.readInt()];
            in.readFully(raw);
            byte[] answer;
            int state = 0;
            try {
                String file = files.get(style);
                if (file == null) {
                    throw new IllegalArgumentException("no voice " + style);
                }
                if (loaded.get(file) == null) {
                    if (loaded.size() >= MAX_LOADED) {
                        String oldest = loaded.keySet().iterator().next();
                        unload.invoke(synth, loaded.remove(oldest));
                    }
                    Object model = allocate.invoke(unsafe, modelClass);
                    open.invoke(model, new File(file).getAbsolutePath());
                    try {
                        Object modelId = id.invoke(model);
                        load.invoke(synth, model, null);
                        loaded.put(file, modelId);
                    } finally {
                        close.invoke(model);
                    }
                }
                String json = (String) query.invoke(synth, new String(raw, StandardCharsets.UTF_8), style);
                json = json.replaceFirst("\"speedScale\"\\s*:\\s*[-+0-9.eE]+", "\"speedScale\":" + speed / 100.0);
                answer = (byte[]) synthesis.invoke(synth, json, style, true);
            } catch (Throwable t) {
                Throwable cause = t instanceof InvocationTargetException && t.getCause() != null ? t.getCause() : t;
                answer = String.valueOf(cause).getBytes(StandardCharsets.UTF_8);
                state = 1;
            }
            out.writeByte(state);
            out.writeInt(answer.length);
            out.write(answer);
            out.flush();
        }
        Runtime.getRuntime().halt(0);
    }

    private static Method hidden(Class<?> owner, String name, Class<?>... types) throws NoSuchMethodException {
        Method m = owner.getDeclaredMethod(name, types);
        m.setAccessible(true);
        return m;
    }
}
