package eeasa.verificacion

import rego.v1

default pareja := "INDETERMINADO"
default invocacion := "INDETERMINADO"
default imprevistos := "INDETERMINADO"

pareja := "ACREDITADO" if {
    input.autenticada
    input.constructor_esperado != ""
    input.constructor == input.constructor_esperado
}

pareja := "REFUTADO" if {
    input.autenticada
    input.constructor_esperado != ""
    input.constructor != input.constructor_esperado
}

parametros_distintos if {
    some k, valor in input.parametros_esperados
    object.get(input.parametros, [k], {"sin_valor_en_entrada": true}) != valor
}

parametros_distintos if {
    count(object.keys(input.parametros_esperados) - object.keys(input.parametros)) > 0
}

invocacion := "ACREDITADO" if {
    input.autenticada
    input.tipo_esperado != ""
    is_object(input.parametros_esperados)
    input.tipo == input.tipo_esperado
    not parametros_distintos
}

invocacion := "REFUTADO" if {
    input.autenticada
    input.tipo_esperado != ""
    input.tipo != input.tipo_esperado
}

invocacion := "REFUTADO" if {
    input.autenticada
    input.tipo_esperado != ""
    is_object(input.parametros_esperados)
    parametros_distintos
}

imprevistos := "ACREDITADO" if {
    input.autenticada
    is_object(input.parametros_esperados)
    count(object.keys(input.parametros) - object.keys(input.parametros_esperados)) == 0
}

imprevistos := "REFUTADO" if {
    input.autenticada
    is_object(input.parametros_esperados)
    count(object.keys(input.parametros) - object.keys(input.parametros_esperados)) > 0
}

default parametros_coinciden := true

parametros_coinciden := false if parametros_distintos

default claves_imprevistas := 0

claves_imprevistas := count(object.keys(input.parametros) - object.keys(input.parametros_esperados)) if {
    is_object(input.parametros_esperados)
}

decision := {
    "pareja": pareja,
    "invocacion": invocacion,
    "imprevistos": imprevistos,
    "observaciones": {
        "tipo_coincide": input.tipo == input.tipo_esperado,
        "parametros_coinciden": parametros_coinciden,
        "claves_imprevistas": claves_imprevistas,
    },
}
