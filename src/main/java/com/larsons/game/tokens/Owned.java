package com.larsons.game.tokens;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * What one account has unlocked ({@link Unlockables}): the ids it owns,
 * each pet's breed or colour as its own ({@code pet_puppy:3}) - or, under the
 * host's override (1025 on the number pad), everything, for the host to look
 * at without spending a ticket.
 */
public final class Owned {

    /** Nothing unlocked. */
    public static final Owned NOTHING = new Owned(Set.of(), false);

    private final Set<String> ids;
    private final boolean everything;

    private Owned(Set<String> ids, boolean everything) {
        this.ids = ids;
        this.everything = everything;
    }

    /** What {@code ids} unlock (ids the catalogue does not know are kept, and mean nothing). */
    public static Owned of(Collection<String> ids) {
        return new Owned(Collections.unmodifiableSet(new LinkedHashSet<>(ids)), false);
    }

    /** Everything there is: the host's override. */
    public static Owned everything(Collection<String> really) {
        return new Owned(Collections.unmodifiableSet(new LinkedHashSet<>(really)), true);
    }

    /** Whether everything is open because of the host's override (not because it was all unlocked). */
    public boolean override() {
        return everything;
    }

    /** The ids really owned (under the override too: what the account has), in the order they came. */
    public Set<String> ids() {
        return ids;
    }

    /**
     * Whether {@code id} is owned: an unlockable ({@code hat_tophat}), or one
     * pet's breed ({@code pet_puppy:3}); a pet's own id ({@code pet_puppy})
     * when any of its breeds is.
     */
    public boolean has(String id) {
        if (id == null) return false;
        if (everything) return Unlockables.of(id) != null;
        if (ids.contains(id)) return true;
        Unlockables.Item i = Unlockables.of(id);
        if (i != null && i.pet() && id.indexOf(':') < 0) return !variants(i).isEmpty();
        return false;
    }

    /** The breeds or colours of {@code pet} owned, in order (all of them under the override). */
    public List<Integer> variants(Unlockables.Item pet) {
        List<Integer> out = new ArrayList<>();
        if (pet == null || !pet.pet()) return out;
        for (int v = 0; v < pet.variants().size(); v++) {
            if (everything || ids.contains(pet.id() + ":" + v)) out.add(v);
        }
        return out;
    }

    /** Every pet owned, as the look would name it, catalogue order. */
    public List<Unlockables.PetPick> pets() {
        List<Unlockables.PetPick> out = new ArrayList<>();
        for (Unlockables.Item i : Unlockables.of(Unlockables.Kind.PET)) {
            for (int v : variants(i)) out.add(new Unlockables.PetPick(i, v));
        }
        return out;
    }

    /** Whether another of {@code pet} can be adopted: a breed or colour of it not owned yet. */
    public boolean canAdopt(Unlockables.Item pet) {
        if (pet == null || !pet.pet()) return false;
        int n = 0;
        for (int v = 0; v < pet.variants().size(); v++) if (ids.contains(pet.id() + ":" + v)) n++;
        return n < pet.variants().size();
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Owned w && w.everything == everything && w.ids.equals(ids);
    }

    @Override
    public int hashCode() {
        return ids.hashCode() * 31 + (everything ? 1 : 0);
    }

    @Override
    public String toString() {
        return (everything ? "everything (override); really " : "") + ids;
    }
}
