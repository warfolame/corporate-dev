package io.github.warfolame.moveorder.domain;

import java.util.regex.Pattern;

/**
 * What the move is: who the customer is, from where to where, and how big it is. Orders made through
 * API v1 (number and title only) have no details; every order made through API v2 has them.
 *
 * <p>The name and the phone are personal data. They are stored and shown to staff, never written to
 * a log, a token or a call to another system. Lists show {@link #maskedPhone()}.
 *
 * @param customerName  who to call, 1..80 characters
 * @param customerPhone digits, spaces, brackets and dashes, 10..20 characters, e.g. {@code +7 701 555 0101}
 * @param fromAddress   where the crew loads, 1..120 characters
 * @param toAddress     where the crew unloads, 1..120 characters
 * @param rooms         1..10
 * @param distanceKm    road distance between the addresses, 0..2000
 * @param floor         floor of the pick-up address, 1..40
 * @param elevator      whether that building has a working elevator
 */
public record MoveDetails(
        String customerName,
        String customerPhone,
        String fromAddress,
        String toAddress,
        int rooms,
        int distanceKm,
        int floor,
        boolean elevator) {

    private static final Pattern PHONE = Pattern.compile("^\\+?[0-9][0-9 ()-]{9,19}$");

    public MoveDetails {
        customerName = text(customerName, "customerName", 80);
        fromAddress = text(fromAddress, "fromAddress", 120);
        toAddress = text(toAddress, "toAddress", 120);
        if (customerPhone == null || !PHONE.matcher(customerPhone.strip()).matches()) {
            throw new IllegalArgumentException("customerPhone must be a phone number");
        }
        customerPhone = customerPhone.strip();
        range(rooms, "rooms", 1, 10);
        range(distanceKm, "distanceKm", 0, 2000);
        range(floor, "floor", 1, 40);
    }

    /** {@code +7 701 555 0101} becomes {@code +7 7** *** **01}: enough to recognise, not enough to call. */
    public String maskedPhone() {
        StringBuilder masked = new StringBuilder(customerPhone.length());
        int digitsSeen = 0;
        int totalDigits = (int) customerPhone.chars().filter(Character::isDigit).count();
        for (char c : customerPhone.toCharArray()) {
            if (Character.isDigit(c)) {
                digitsSeen++;
                boolean keep = digitsSeen <= 2 || digitsSeen > totalDigits - 2;
                masked.append(keep ? c : '*');
            } else {
                masked.append(c);
            }
        }
        return masked.toString();
    }

    /** The title an order gets when the client sends none: {@code 3-room: Abay 10 -> Dostyk 5}. */
    public String defaultTitle() {
        return rooms + "-room: " + fromAddress + " -> " + toAddress;
    }

    private static String text(String value, String name, int max) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank");
        }
        String stripped = value.strip();
        if (stripped.length() > max) {
            throw new IllegalArgumentException(name + " must be at most " + max + " characters");
        }
        return stripped;
    }

    private static void range(int value, String name, int min, int max) {
        if (value < min || value > max) {
            throw new IllegalArgumentException(name + " must be between " + min + " and " + max);
        }
    }
}
