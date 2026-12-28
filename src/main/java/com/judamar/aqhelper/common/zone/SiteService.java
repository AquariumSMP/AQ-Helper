package com.judamar.aqhelper.common.zone;

import com.judamar.aqhelper.common.model.Box;
import com.judamar.aqhelper.common.model.Msg;
import com.judamar.aqhelper.common.model.Site;
import com.judamar.aqhelper.common.model.Zone;
import com.judamar.aqhelper.common.model.ZoneSet;
import com.judamar.aqhelper.common.model.ZoneType;
import com.judamar.aqhelper.common.net.SitePackets;
import com.judamar.aqhelper.common.net.ZonePackets;
import com.judamar.aqhelper.common.storage.SiteStore;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Rules for creating and deleting sites. An empty result means done; otherwise it is the error key. */
public final class SiteService {
    private static final Logger LOGGER = LoggerFactory.getLogger("aqhelper");
    public static final int MAX_CHUNKS = 64;
    public static final int MAX_SITES = 32;

    /** A request with its selection already checked. Made off the server thread, as CountManager.Area. */
    public record Area(UUID id, String name, Optional<String> problem, String dimension, ZoneSet zones) {
        public static Area of(SitePackets.Create request, String dimension) {
            Optional<String> problem = ZoneService.selectionProblem(request.boxes())
                    .map(key -> key.equals(Msg.ZONE_TOO_BIG) ? Msg.SITE_TOO_BIG : key);
            ZoneSet zones = ZoneSet.EMPTY;
            if (problem.isEmpty()) {
                zones = new ZoneSet(List.of(new Zone(request.id().toString(), ZoneType.SITE, dimension, request.boxes())));
                if (zones.chunks().size() > MAX_CHUNKS) {
                    problem = Optional.of(Msg.SITE_TOO_BIG);
                    zones = ZoneSet.EMPTY;
                }
            }
            return new Area(request.id(), request.name(), problem, dimension, zones);
        }
    }

    private final SiteStore store;
    private List<Site> sites;
    /** The set of each site, so that joining them does not walk their boxes. */
    private List<ZoneSet> sets;
    private ZoneSet base;
    private ZoneSet joined;

    public SiteService(SiteStore store) {
        this.store = store;
        this.sites = List.copyOf(store.load());
        this.sets = sites.stream().map(SiteService::set).toList();
    }

    /** The same instance until a change. */
    public List<Site> sites() {
        return sites;
    }

    /** The zones and the sites as one set: the same instance until either changes. */
    public ZoneSet with(ZoneSet zones) {
        if (joined == null || zones != base) {
            List<ZoneSet> all = new ArrayList<>();
            all.add(zones);
            all.addAll(sets);
            joined = ZoneSet.join(all);
            base = zones;
        }
        return joined;
    }

    /** dimension, x and z are where the player is now. */
    public Optional<String> create(UUID owner, String ownerName, String dimension, double x, double z, Area area,
            ZoneSet zones) {
        if (area.problem().isPresent()) return area.problem();
        String name = area.name().strip();
        if (name.isEmpty()) return Optional.of(Msg.BAD_NAME);
        if (name.length() > ZonePackets.MAX_NAME) name = name.substring(0, ZonePackets.MAX_NAME);
        if (find(area.id()).isPresent()) return Optional.of(Msg.SITE_EXISTS);
        if (sites.size() >= MAX_SITES) return Optional.of(Msg.TOO_MANY_SITES);
        if (!dimension.equals(area.dimension()) || !area.zones().chunks().keySet().stream().allMatch(chunk ->
                chunk.squaredDistance(x, z) <= ZoneService.MAX_DISTANCE * ZoneService.MAX_DISTANCE)) {
            return Optional.of(Msg.SITE_TOO_FAR);
        }
        if (overlaps(area, with(zones))) return Optional.of(Msg.SITE_OVERLAPS);

        List<Site> next = new ArrayList<>(sites);
        next.add(new Site(area.id(), name, owner, ownerName, area.dimension(), area.zones().zones().get(0).boxes()));
        return apply(next);
    }

    public Optional<String> delete(UUID player, boolean op, UUID id) {
        Optional<Site> site = find(id);
        if (site.isEmpty()) return Optional.of(Msg.SITE_NOT_FOUND);
        if (!op && !site.get().owner().equals(player)) return Optional.of(Msg.SITE_NOT_OWNER);
        List<Site> next = new ArrayList<>(sites);
        next.remove(site.get());
        return apply(next);
    }

    private static ZoneSet set(Site site) {
        return new ZoneSet(List.of(site.zone()));
    }

    private Optional<Site> find(UUID id) {
        return sites.stream().filter(site -> site.id().equals(id)).findFirst();
    }

    private static boolean overlaps(Area area, ZoneSet taken) {
        // boxes are compared only if they can meet at all
        if (Collections.disjoint(area.zones().chunks().keySet(), taken.chunks().keySet())) return false;
        List<Box> boxes = area.zones().zones().get(0).boxes();
        for (Zone zone : taken.zones()) {
            if (!zone.dimension().equals(area.dimension())) continue;
            for (Box other : zone.boxes()) {
                if (boxes.stream().anyMatch(other::intersects)) return true;
            }
        }
        return false;
    }

    /** The change takes effect only once it is on disk. */
    private Optional<String> apply(List<Site> next) {
        try {
            store.save(next);
        } catch (IOException e) {
            LOGGER.error("AQ-Helper: could not save sites", e);
            return Optional.of(Msg.SAVE_FAILED);
        }
        // the sites that stay keep their set
        List<ZoneSet> nextSets = next.stream()
                .map(site -> {
                    int at = sites.indexOf(site);
                    return at < 0 ? set(site) : sets.get(at);
                })
                .toList();
        sites = List.copyOf(next);
        sets = nextSets;
        joined = null;
        return Optional.empty();
    }
}
