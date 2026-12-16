vec3 skyLinear(vec3 colour) {
    return mix(colour / 12.92, pow((colour + 0.055) / 1.055, vec3(2.4)),
               step(vec3(0.04045), colour));
}

vec3 skyDisplay(vec3 colour) {
    return mix(colour * 12.92, 1.055 * pow(colour, vec3(1.0 / 2.4)) - 0.055,
               step(vec3(0.0031308), colour));
}
