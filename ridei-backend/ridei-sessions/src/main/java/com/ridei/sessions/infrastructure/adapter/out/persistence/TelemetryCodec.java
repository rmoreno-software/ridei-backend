package com.ridei.sessions.infrastructure.adapter.out.persistence;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import com.ridei.sessions.domain.model.GeoPoint;
import com.ridei.sessions.domain.model.TelemetrySample;

/**
 * Formato {@value #ENCODING} (pla §0.2): GZIP de, por muestra, {@code long} tiempo (epoch ms),
 * {@code double} latitud y longitud, un {@code byte} con la máscara de presencia de los campos
 * opcionales y un {@code float} por cada campo presente, en este orden: velocidad, precisión,
 * inclinación, altitud GPS, precisión vertical y altitud del barómetro.
 *
 * <p>Lee también {@value #V1}: tiempo, latitud, longitud y tres {@code float} (velocidad,
 * precisión, inclinación; {@code NaN} = ausente), sin altitud.
 */
final class TelemetryCodec {

    static final String ENCODING = "ridei-bin-v2";
    static final String V1 = "ridei-bin-v1";

    private TelemetryCodec() {}

    static byte[] encode(List<TelemetrySample> samples) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
            out.writeInt(samples.size());
            for (TelemetrySample s : samples) {
                out.writeLong(s.timeMillis());
                out.writeDouble(s.position().latitude());
                out.writeDouble(s.position().longitude());
                Double[] optional = optional(s);
                int mask = 0;
                for (int i = 0; i < optional.length; i++) if (optional[i] != null) mask |= 1 << i;
                out.writeByte(mask);
                for (Double value : optional) if (value != null) out.writeFloat(value.floatValue());
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    static List<TelemetrySample> decode(String encoding, byte[] data) {
        boolean v1 = V1.equals(encoding);
        if (!v1 && !ENCODING.equals(encoding)) throw new IllegalStateException("Unknown telemetry encoding " + encoding);
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(data)))) {
            int count = in.readInt();
            List<TelemetrySample> samples = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                long time = in.readLong();
                GeoPoint position = GeoPoint.of(in.readDouble(), in.readDouble());
                if (v1) {
                    samples.add(new TelemetrySample(time, position, orNull(in.readFloat()), orNull(in.readFloat()), orNull(in.readFloat())));
                    continue;
                }
                int mask = in.readUnsignedByte();
                Double[] values = new Double[6];
                for (int field = 0; field < values.length; field++) {
                    if ((mask & (1 << field)) != 0) values[field] = (double) in.readFloat();
                }
                samples.add(new TelemetrySample(time, position, values[0], values[1], values[2], values[3], values[4], values[5]));
            }
            return samples;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Double[] optional(TelemetrySample s) {
        return new Double[] {s.speedMps(), s.accuracyMeters(), s.leanDegrees(), s.altitudeMeters(), s.altitudeAccuracyMeters(),
            s.barometricAltitudeMeters()};
    }

    private static Double orNull(float value) {
        return Float.isNaN(value) ? null : (double) value;
    }
}
