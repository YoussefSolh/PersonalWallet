package com.youssefsolh.personalwallet

import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runner.manipulation.Ordering
import org.junit.runners.Suite
import org.junit.runners.model.RunnerBuilder
import java.io.File
import java.lang.reflect.Modifier
import java.util.Random

/** Only for one run: a third of all test classes, they and their tests in an order drawn by lot. */
class Shuffled(klass: Class<*>, builder: RunnerBuilder) : Suite(builder, klass, classesFor(klass.simpleName)) {
    init {
        Ordering.shuffledBy(Random(klass.simpleName.hashCode().toLong())).apply(this)
        println("ORDER ${klass.simpleName}: ${children.size} classes, first ${children.take(3).map { it.description.className }}")
    }
}

/** The name ends in the lot, a letter, and the part, a number from 0 to 2. */
private fun classesFor(name: String): Array<Class<*>> {
    val root = File(Shuffled::class.java.protectionDomain.codeSource.location.toURI())
    val all = root.walkTopDown().filter { it.extension == "class" && '$' !in it.name }
        .map { it.relativeTo(root).path.removeSuffix(".class").replace(File.separatorChar, '.') }
        .map { Class.forName(it, false, Shuffled::class.java.classLoader) }
        .filter { type -> !Modifier.isAbstract(type.modifiers) && type.methods.any { it.isAnnotationPresent(Test::class.java) } }
        .sortedBy { it.name }.toList()
    check(all.size > 250) { "Only ${all.size} test classes in $root" }
    val lot = all.shuffled(Random(name.dropLast(1).last().code.toLong()))
    return lot.filterIndexed { index, _ -> index % 3 == name.last().digitToInt() }.toTypedArray()
}

@RunWith(Shuffled::class) class ShuffledA0
@RunWith(Shuffled::class) class ShuffledA1
@RunWith(Shuffled::class) class ShuffledA2
@RunWith(Shuffled::class) class ShuffledB0
@RunWith(Shuffled::class) class ShuffledB1
@RunWith(Shuffled::class) class ShuffledB2
