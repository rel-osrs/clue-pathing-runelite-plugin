package com.shortestclue;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/**
 * Test tools only (src/test, never in the plugin jar): reads, sets and calls private members of Shortest Clue and of
 * RuneLite's clue plugin, so the debug plugin needs no hooks in the plugin itself.
 */
public final class Peek
{
	private Peek()
	{
	}

	/** The value of a field declared on the object's class or one of its superclasses. */
	@SuppressWarnings("unchecked")
	public static <T> T get(Object target, String name)
	{
		try
		{
			return (T) field(target.getClass(), name).get(target);
		}
		catch (IllegalAccessException e)
		{
			throw new IllegalStateException(e);
		}
	}

	/** The value of a static field. */
	@SuppressWarnings("unchecked")
	public static <T> T getStatic(Class<?> type, String name)
	{
		try
		{
			return (T) field(type, name).get(null);
		}
		catch (IllegalAccessException e)
		{
			throw new IllegalStateException(e);
		}
	}

	public static void set(Object target, String name, Object value)
	{
		try
		{
			field(target.getClass(), name).set(target, value);
		}
		catch (IllegalAccessException e)
		{
			throw new IllegalStateException(e);
		}
	}

	/** Calls a method declared on the object's class (or a superclass) with this name and number of arguments. */
	@SuppressWarnings("unchecked")
	public static <T> T call(Object target, String name, Object... args)
	{
		return (T) invoke(target.getClass(), target, name, args);
	}

	@SuppressWarnings("unchecked")
	public static <T> T callStatic(Class<?> type, String name, Object... args)
	{
		return (T) invoke(type, null, name, args);
	}

	private static Object invoke(Class<?> type, Object target, String name, Object[] args)
	{
		for (Class<?> c = type; c != null; c = c.getSuperclass())
		{
			for (Method method : c.getDeclaredMethods())
			{
				if (method.getName().equals(name) && method.getParameterCount() == args.length)
				{
					try
					{
						method.setAccessible(true);
						return method.invoke(target, args);
					}
					catch (IllegalAccessException e)
					{
						throw new IllegalStateException(e);
					}
					catch (InvocationTargetException e)
					{
						Throwable cause = e.getCause();
						throw cause instanceof RuntimeException ? (RuntimeException) cause : new IllegalStateException(cause);
					}
				}
			}
		}
		throw new IllegalStateException("No method " + name + " with " + args.length + " arguments on " + type.getName());
	}

	private static Field field(Class<?> type, String name)
	{
		for (Class<?> c = type; c != null; c = c.getSuperclass())
		{
			try
			{
				Field field = c.getDeclaredField(name);
				field.setAccessible(true);
				return field;
			}
			catch (NoSuchFieldException e)
			{
				// Try the superclass
			}
		}
		throw new IllegalStateException("No field " + name + " on " + type.getName());
	}
}
