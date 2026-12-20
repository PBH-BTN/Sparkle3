package com.ghostchu.btn.sparkle.service.export;

import com.ghostchu.btn.sparkle.controller.admin.dto.BanRankingModels.Snapshot;
import com.ghostchu.btn.sparkle.service.impl.BanRankingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.OutputStream;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

@Service
@RequiredArgsConstructor
public class BanRankingExport {
    private final BanRankingService service;

    public void write(Snapshot snapshot, OutputStream output) throws IOException {
        try (var zip = new ZipOutputStream(output)) {
            zip.putNextEntry(new ZipEntry("ban-ranking.csv"));
            zip.write(new byte[]{(byte) 0xef, (byte) 0xbb, (byte) 0xbf});
            zip.write(XzCsvWriter.csv(List.of("rank", "network", "ip_version", "country_iso", "country",
                    "province", "city", "district", "isp", "ban_count", "percentage", "window_start", "window_end")));
            int rank = 0;
            while (rank < snapshot.ipv4() + snapshot.ipv6()) {
                for (var row : service.rows(snapshot, rank, 500)) {
                    var geo = row.peerGeoip();
                    var country = geo == null ? null : geo.getCountry();
                    var city = geo == null ? null : geo.getCity();
                    var network = geo == null ? null : geo.getNetwork();
                    zip.write(XzCsvWriter.csv(List.of(Integer.toString(++rank), row.network(), "IPv" + row.version(),
                            safe(country == null ? null : country.getIso()), safe(country == null ? null : country.getName()),
                            safe(city == null ? null : city.getCnProvince()),
                            safe(city == null ? null : city.getCnCity() == null ? city.getName() : city.getCnCity()),
                            safe(city == null ? null : city.getCnDistricts()), safe(network == null ? null : network.getIsp()),
                            Long.toString(row.bans()), String.format(Locale.ROOT, "%.6f", 100.0 * row.bans() / snapshot.bans()),
                            snapshot.start(), snapshot.end())));
                }
            }
            zip.closeEntry();
        }
    }

    private static String safe(String text) {
        return text == null ? "" : XzCsvWriter.protectFormula(text);
    }
}
