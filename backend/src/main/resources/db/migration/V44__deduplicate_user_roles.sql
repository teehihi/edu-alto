-- Keep only the highest-priority role (ADMIN > INSTRUCTOR > STUDENT) for each user
delete from user_roles ur
where exists (
    select 1
    from roles r
    join user_roles ur2 on ur2.user_id = ur.user_id
    join roles r2 on r2.id = ur2.role_id
    where r.id = ur.role_id
      and (
        case r2.name
          when 'ADMIN' then 3
          when 'INSTRUCTOR' then 2
          when 'STUDENT' then 1
          else 0
        end
      ) > (
        case r.name
          when 'ADMIN' then 3
          when 'INSTRUCTOR' then 2
          when 'STUDENT' then 1
          else 0
        end
      )
);
